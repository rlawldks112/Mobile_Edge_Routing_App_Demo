package com.kimjiahn.llmexperimentdemo.inference

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.kimjiahn.llmexperimentdemo.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

object DummyLocalEngine : InferenceEngine {
    private const val TAG = "LLAMA_LOCAL_ENGINE"
    private const val MODEL_DIR = "models"
    private const val DEFAULT_CONTEXT_SIZE = 4096
    private val GGUF_MAGIC = byteArrayOf(0x47, 0x47, 0x55, 0x46)

    private val mutex = Mutex()

    @Volatile
    private var nativeInitialized = false

    @Volatile
    private var loadedModelPath: String? = null

    @Volatile
    private var loadedModelName: String? = null

    val currentModelName: String?
        get() = loadedModelName

    val isModelLoaded: Boolean
        get() = loadedModelPath != null

    // Debug only: forces generate() to return a fake local success with this confidence value.
    // null = real behavior. Only active in BuildConfig.DEBUG builds.
    @Volatile
    var debugFakeConfidence: Float? = null

    suspend fun loadModelFromUri(context: Context, uri: Uri): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val modelFile = copyModelToPrivateStorage(context, uri)
                loadModelFile(context, modelFile)
                modelFile.name
            }
        }

    fun destroy() {
        runCatching {
            LlamaNative.shutdown()
        }.onFailure {
            Log.w(TAG, "Failed to shutdown llama.cpp backend", it)
        }
        nativeInitialized = false
        loadedModelPath = null
        loadedModelName = null
    }

    override suspend fun generate(request: InferenceRequest): InferenceResult =
        withContext(Dispatchers.IO) {
            val startMs = System.currentTimeMillis()
            Log.d(TAG, "Local llama.cpp inference start queryId=${request.queryId}")

            if (BuildConfig.DEBUG) {
                debugFakeConfidence?.let { fakeConf ->
                    Log.d("DEBUG_HYBRID_FAKE_LOCAL_RESULT",
                        "queryId=${request.queryId} fakeConfidence=$fakeConf")
                    return@withContext InferenceResult(
                        text = "[DEBUG_LOCAL] fake response for ${request.queryId}",
                        confidence = fakeConf,
                        success = true,
                        errorType = null,
                        modelName = "debug_fake_model",
                        localLatencyMs = System.currentTimeMillis() - startMs,
                        edgeClientLatencyMs = null,
                        serverLatencyMs = null,
                        inputTokens = null,
                        outputTokens = null,
                        fallbackUsed = false,
                        finalAnswerSource = "LOCAL"
                    )
                }
            }

            mutex.withLock {
                val modelName = loadedModelName
                if (loadedModelPath == null || modelName == null) {
                    return@withContext failureResult(
                        startMs = startMs,
                        errorType = "LOCAL_MODEL_NOT_LOADED",
                        message = "Select a GGUF model before running local inference."
                    )
                }

                runCatching {
                    LlamaNative.generate(
                        prompt = request.prompt,
                        maxTokens = request.maxTokens,
                        temperature = request.temperature
                    )
                }.fold(
                    onSuccess = { rawText ->
                        val latencyMs = System.currentTimeMillis() - startMs
                        when {
                            rawText.startsWith("ERROR:") -> {
                                Log.e("LLAMA_LOCAL_GENERATION_ERROR",
                                    "queryId=${request.queryId} error=$rawText latencyMs=$latencyMs")
                                failureResult(startMs, "LOCAL_GENERATION_FAILED", rawText)
                            }
                            rawText.isBlank() -> {
                                Log.w("LLAMA_LOCAL_GENERATION_EMPTY",
                                    "queryId=${request.queryId} blank response latencyMs=$latencyMs")
                                failureResult(startMs, "LOCAL_EMPTY_RESPONSE", "empty response from native generate")
                            }
                            else -> {
                                val trimmed = rawText.trim()
                                val conf = computeConfidenceV0(trimmed, request.queryId, latencyMs)
                                Log.d(TAG, "Local llama.cpp inference done queryId=${request.queryId} latencyMs=$latencyMs conf=$conf")
                                InferenceResult(
                                    text = trimmed,
                                    confidence = conf,
                                    success = true,
                                    errorType = null,
                                    modelName = modelName,
                                    localLatencyMs = latencyMs,
                                    edgeClientLatencyMs = null,
                                    serverLatencyMs = null,
                                    inputTokens = null,
                                    outputTokens = null,
                                    fallbackUsed = false,
                                    finalAnswerSource = "LOCAL"
                                )
                            }
                        }
                    },
                    onFailure = { error ->
                        Log.e(TAG, "Local llama.cpp inference crashed", error)
                        failureResult(startMs, "LOCAL_GENERATION_EXCEPTION", error.message ?: "Unknown error")
                    }
                )
            }
        }

    private suspend fun loadModelFile(context: Context, file: File) {
        mutex.withLock {
            initializeNativeIfNeeded(context)
            LlamaNative.unload()
            val error = LlamaNative.loadModel(
                modelPath = file.absolutePath,
                contextSize = DEFAULT_CONTEXT_SIZE,
                threadCount = 0
            )
            if (error != null) {
                throw IllegalStateException(error)
            }
            loadedModelPath = file.absolutePath
            loadedModelName = file.name
            Log.i(TAG, "Loaded local GGUF model: ${file.absolutePath}")
        }
    }

    private fun initializeNativeIfNeeded(context: Context) {
        if (!nativeInitialized) {
            val nativeDir = context.applicationInfo.nativeLibraryDir
            LlamaNative.init(nativeDir)
            nativeInitialized = true
        }
    }

    private fun copyModelToPrivateStorage(context: Context, uri: Uri): File {
        val metadata = queryDocumentMetadata(context, uri)
        val fileName = metadata.displayName
            ?.sanitizeFileName()
            ?.takeIf { it.isNotBlank() }
            ?: "model-${System.currentTimeMillis()}.gguf"

        val modelDir = File(context.filesDir, MODEL_DIR).also { dir ->
            if (dir.exists() && !dir.isDirectory) {
                dir.delete()
            }
            if (!dir.exists()) {
                dir.mkdirs()
            }
        }

        val destination = File(modelDir, fileName)
        if (destination.exists() &&
            destination.length() > 0L &&
            metadata.sizeBytes != null &&
            destination.length() == metadata.sizeBytes &&
            destination.hasGgufMagic()
        ) {
            Log.i(TAG, "Reusing copied model: ${destination.absolutePath}")
            return destination
        }

        val tempDestination = File(modelDir, "$fileName.tmp")
        if (tempDestination.exists()) {
            tempDestination.delete()
        }

        context.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Cannot open selected model file" }
            FileOutputStream(tempDestination).use { output ->
                input.copyTo(output)
            }
        }

        require(tempDestination.length() > 0L) { "Selected model copied as an empty file" }
        metadata.sizeBytes?.let { expectedSize ->
            require(tempDestination.length() == expectedSize) {
                "Model copy is incomplete: copied=${tempDestination.length()} bytes expected=$expectedSize bytes"
            }
        }
        require(tempDestination.hasGgufMagic()) {
            "Selected file is not a GGUF model. First bytes=${tempDestination.firstBytesHex()}"
        }

        if (destination.exists() && !destination.delete()) {
            throw IllegalStateException("Cannot replace previous copied model: ${destination.absolutePath}")
        }
        require(tempDestination.renameTo(destination)) {
            "Cannot finalize copied model file: ${destination.absolutePath}"
        }

        Log.i(TAG, "Copied GGUF model to ${destination.absolutePath} size=${destination.length()} bytes")
        return destination
    }

    private fun queryDocumentMetadata(context: Context, uri: Uri): DocumentMetadata {
        val projection = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) {
                DocumentMetadata(displayName = null, sizeBytes = null)
            } else {
                DocumentMetadata(
                    displayName = cursor.getStringOrNull(OpenableColumns.DISPLAY_NAME),
                    sizeBytes = cursor.getLongOrNull(OpenableColumns.SIZE)
                )
            }
        } ?: DocumentMetadata(displayName = null, sizeBytes = null)
    }

    private fun String.sanitizeFileName(): String =
        replace(Regex("[^A-Za-z0-9._-]"), "_")

    private fun Cursor.getStringOrNull(columnName: String): String? {
        val index = getColumnIndex(columnName)
        return if (index >= 0 && !isNull(index)) getString(index) else null
    }

    private fun Cursor.getLongOrNull(columnName: String): Long? {
        val index = getColumnIndex(columnName)
        return if (index >= 0 && !isNull(index)) getLong(index) else null
    }

    private fun File.hasGgufMagic(): Boolean {
        if (length() < GGUF_MAGIC.size) return false
        val buffer = ByteArray(GGUF_MAGIC.size)
        inputStream().use { input ->
            if (input.read(buffer) != GGUF_MAGIC.size) return false
        }
        return buffer.contentEquals(GGUF_MAGIC)
    }

    private fun File.firstBytesHex(count: Int = 8): String {
        if (!exists() || length() == 0L) return "<empty>"
        val size = minOf(count, length().toInt())
        val buffer = ByteArray(size)
        RandomAccessFile(this, "r").use { file ->
            file.readFully(buffer)
        }
        return buffer.joinToString(" ") { "%02X".format(it) }
    }

    private fun failureResult(startMs: Long, errorType: String, message: String): InferenceResult =
        InferenceResult(
            text = null,
            confidence = null,
            success = false,
            errorType = "$errorType: $message",
            modelName = loadedModelName,
            localLatencyMs = System.currentTimeMillis() - startMs,
            edgeClientLatencyMs = null,
            serverLatencyMs = null,
            inputTokens = null,
            outputTokens = null,
            fallbackUsed = false,
            finalAnswerSource = "LOCAL"
        )

    // ── Confidence v0 ──────────────────────────────────────────────────────────
    // Heuristic confidence for Hybrid fallback decisions.
    // NOT logprob-based — output-text analysis only.
    // Returns Float in [0.35, 0.85] based on response quality signals.
    // DummyHybridEngine uses threshold 0.6: conf < 0.6 → fallback to Edge.
    private fun computeConfidenceV0(text: String, queryId: String, latencyMs: Long): Float {
        val preview = if (text.length > 60) text.substring(0, 60) + "..." else text
        val conf: Float
        val reason: String
        when {
            hasMmluAnswer(text)      -> { conf = 0.85f; reason = "mmlu_answer_detected" }
            hasNumericAnswer(text)   -> { conf = 0.85f; reason = "numeric_answer_detected" }
            text.length < 5          -> { conf = 0.35f; reason = "too_short len=${text.length}" }
            hasHighRepetition(text)  -> { conf = 0.40f; reason = "high_repetition" }
            else                     -> { conf = 0.75f; reason = "normal_response" }
        }
        Log.d("LLAMA_LOCAL_CONFIDENCE",
            "queryId=$queryId conf=$conf reason=$reason len=${text.length} latencyMs=${latencyMs}ms preview=$preview")
        if (conf >= 0.6f) {
            Log.d("LLAMA_LOCAL_CONFIDENCE_OK",
                "queryId=$queryId conf=$conf reason=$reason")
        } else {
            Log.w("LLAMA_LOCAL_CONFIDENCE_LOW",
                "queryId=$queryId conf=$conf reason=$reason — will trigger Edge fallback")
        }
        return conf
    }

    // Standalone A/B/C/D token — typical MMLU format answer
    private fun hasMmluAnswer(text: String): Boolean =
        Regex("""(?i)\b([ABCD])\b""").containsMatchIn(text)

    // Any digit sequence — numeric answer signal (GSM8K, arithmetic, etc.)
    private fun hasNumericAnswer(text: String): Boolean =
        Regex("""\d+""").containsMatchIn(text)

    // Any 4-char n-gram appearing 6+ times → degenerate repetitive output
    private fun hasHighRepetition(text: String): Boolean {
        if (text.length < 20) return false
        val counts = mutableMapOf<String, Int>()
        for (i in 0..text.length - 4) {
            val ng = text.substring(i, i + 4)
            val cnt = (counts[ng] ?: 0) + 1
            counts[ng] = cnt
            if (cnt >= 6) return true
        }
        return false
    }

    private data class DocumentMetadata(
        val displayName: String?,
        val sizeBytes: Long?
    )
}
