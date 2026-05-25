package com.kimjiahn.llmexperimentdemo.inference

@Suppress("UNUSED_PARAMETER")
object LlamaNative {
    fun init(nativeDir: String) = Unit

    fun shutdown() = Unit

    fun unload() = Unit

    fun loadModel(
        modelPath: String,
        contextSize: Int,
        threadCount: Int
    ): String? = "LOCAL_BACKEND_UNAVAILABLE: Native local backend is not bundled in this server-only build."

    fun generate(
        prompt: String,
        maxTokens: Int,
        temperature: Float
    ): String = "ERROR: LOCAL_BACKEND_UNAVAILABLE: Native local backend is not bundled in this server-only build."
}
