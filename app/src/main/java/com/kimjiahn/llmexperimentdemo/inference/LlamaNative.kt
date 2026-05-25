package com.kimjiahn.llmexperimentdemo.inference

import android.util.Log

object LlamaNative {
    private const val LIB_NAME = "llama_jni"

    @Volatile
    private var libraryLoaded = false

    init {
        try {
            System.loadLibrary(LIB_NAME)
            libraryLoaded = true
            Log.i("DEBUG_LLAMA_NATIVE_LOAD_LIBRARY", "Loaded $LIB_NAME successfully")
        } catch (e: UnsatisfiedLinkError) {
            Log.e("DEBUG_LLAMA_NATIVE_LOAD_LIBRARY", "Failed to load $LIB_NAME: ${e.message}")
        }
    }

    fun init(nativeDir: String): String? {
        Log.d("DEBUG_LLAMA_NATIVE_INIT", "init nativeDir=$nativeDir loaded=$libraryLoaded")
        if (!libraryLoaded) return "LLAMA_JNI_NOT_LOADED"
        return nativeInit(nativeDir)
    }

    fun loadModel(modelPath: String, contextSize: Int, threadCount: Int): String? {
        Log.d("DEBUG_LLAMA_NATIVE_LOAD_MODEL", "loadModel path=$modelPath ctx=$contextSize threads=$threadCount")
        if (!libraryLoaded) return "LLAMA_JNI_NOT_LOADED"
        return nativeLoadModel(modelPath, contextSize, threadCount)
    }

    fun generate(prompt: String, maxTokens: Int, temperature: Float): String {
        Log.d("DEBUG_LLAMA_NATIVE_GENERATE", "generate maxTokens=$maxTokens temp=$temperature")
        if (!libraryLoaded) return "ERROR: LLAMA_JNI_NOT_LOADED"
        return nativeGenerate(prompt, maxTokens, temperature)
    }

    fun unload() {
        Log.d("DEBUG_LLAMA_NATIVE_UNLOAD", "unload called loaded=$libraryLoaded")
        if (!libraryLoaded) return
        nativeUnload()
    }

    fun shutdown() {
        Log.d("DEBUG_LLAMA_NATIVE_SHUTDOWN", "shutdown called loaded=$libraryLoaded")
        if (!libraryLoaded) return
        nativeShutdown()
    }

    private external fun nativeInit(nativeDir: String): String?
    private external fun nativeLoadModel(modelPath: String, contextSize: Int, threadCount: Int): String?
    private external fun nativeGenerate(prompt: String, maxTokens: Int, temperature: Float): String
    private external fun nativeUnload()
    private external fun nativeShutdown()
}
