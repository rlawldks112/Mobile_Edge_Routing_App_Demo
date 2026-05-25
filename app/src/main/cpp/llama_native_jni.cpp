#include <jni.h>
#include <string>
#include <cstdio>
#include <atomic>
#include <android/log.h>
#include "llama.h"

#define LOG_TAG "LLAMA_JNI_NATIVE"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)

static llama_model   *g_model   = nullptr;
static llama_context *g_context = nullptr;
static std::atomic<bool> g_backend_initialized{false};

static void llama_log_to_android(
        ggml_log_level level, const char *text, void * /*user_data*/) {
    switch (level) {
        case GGML_LOG_LEVEL_ERROR: LOGE("llama.cpp: %s", text); break;
        case GGML_LOG_LEVEL_WARN:  LOGI("llama.cpp WARN: %s", text); break;
        default:                   LOGD("llama.cpp: %s", text); break;
    }
}

extern "C" {

// init(nativeDir: String): String?
JNIEXPORT jstring JNICALL
Java_com_kimjiahn_llmexperimentdemo_inference_LlamaNative_nativeInit(
        JNIEnv *env, jobject /*thiz*/, jstring nativeDir) {
    const char *dir = env->GetStringUTFChars(nativeDir, nullptr);
    LOGI("LLAMA_JNI_NATIVE_BACKEND_INIT: nativeInit nativeDir=%s backend_already=%s",
         dir, g_backend_initialized.load() ? "true" : "false");
    env->ReleaseStringUTFChars(nativeDir, dir);

    if (!g_backend_initialized.exchange(true)) {
        llama_log_set(llama_log_to_android, nullptr);
        llama_backend_init();
        LOGI("LLAMA_JNI_NATIVE_BACKEND_INIT: llama_backend_init done");
    }
    return nullptr; // null = success
}

// loadModel(modelPath, contextSize, threadCount): String?
// Returns null on success, error string on failure.
JNIEXPORT jstring JNICALL
Java_com_kimjiahn_llmexperimentdemo_inference_LlamaNative_nativeLoadModel(
        JNIEnv *env, jobject /*thiz*/,
        jstring modelPath, jint contextSize, jint threadCount) {
    const char *path = env->GetStringUTFChars(modelPath, nullptr);
    LOGI("LLAMA_JNI_NATIVE_LOAD_START: path=%s ctx=%d threads=%d", path, contextSize, threadCount);

    // 1. File existence check
    {
        FILE *f = fopen(path, "rb");
        if (!f) {
            LOGE("LLAMA_JNI_NATIVE_MODEL_LOAD_ERROR: file not found path=%s", path);
            std::string err = std::string("NATIVE_FILE_NOT_FOUND: ") + path;
            env->ReleaseStringUTFChars(modelPath, path);
            return env->NewStringUTF(err.c_str());
        }
        fclose(f);
        LOGI("LLAMA_JNI_NATIVE_LOAD_FILE_OK: file exists path=%s", path);
    }

    // 2. Unload previous state
    if (g_context) { llama_free(g_context);        g_context = nullptr; }
    if (g_model)   { llama_model_free(g_model);    g_model   = nullptr; }

    // 3. Load model (CPU-only, no GPU offload)
    llama_model_params model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0;

    llama_model *model = llama_model_load_from_file(path, model_params);
    env->ReleaseStringUTFChars(modelPath, path);

    if (!model) {
        LOGE("LLAMA_JNI_NATIVE_MODEL_LOAD_ERROR: llama_model_load_from_file returned null");
        return env->NewStringUTF(
            "NATIVE_MODEL_LOAD_FAILED: llama_model_load_from_file returned null");
    }
    g_model = model;
    LOGI("LLAMA_JNI_NATIVE_MODEL_LOAD_OK: model=%p", (void *)g_model);

    // 4. Create context
    llama_context_params ctx_params  = llama_context_default_params();
    ctx_params.n_ctx                 = (uint32_t)(contextSize > 0 ? contextSize : 2048);
    ctx_params.n_threads             = (int32_t)(threadCount  > 0 ? threadCount : 4);
    ctx_params.n_threads_batch       = ctx_params.n_threads;

    llama_context *ctx = llama_init_from_model(g_model, ctx_params);
    if (!ctx) {
        LOGE("LLAMA_JNI_NATIVE_CONTEXT_CREATE_ERROR: llama_init_from_model returned null");
        llama_model_free(g_model);
        g_model = nullptr;
        return env->NewStringUTF(
            "NATIVE_CONTEXT_CREATE_FAILED: llama_init_from_model returned null");
    }
    g_context = ctx;
    LOGI("LLAMA_JNI_NATIVE_CONTEXT_CREATE_OK: ctx=%p n_ctx=%u threads=%d",
         (void *)g_context, ctx_params.n_ctx, ctx_params.n_threads);
    return nullptr; // null = success
}

// generate(prompt, maxTokens, temperature): String
// Step Native-2A stub — real token generation in Step Native-2B.
JNIEXPORT jstring JNICALL
Java_com_kimjiahn_llmexperimentdemo_inference_LlamaNative_nativeGenerate(
        JNIEnv *env, jobject /*thiz*/,
        jstring prompt, jint maxTokens, jfloat temperature) {
    const char *p = env->GetStringUTFChars(prompt, nullptr);
    std::string promptStr(p);
    env->ReleaseStringUTFChars(prompt, p);

    bool loaded = (g_model != nullptr && g_context != nullptr);
    std::string preview = promptStr.length() > 60
                          ? promptStr.substr(0, 60) + "..."
                          : promptStr;
    LOGI("LLAMA_JNI_NATIVE_GENERATE_STUB: model_loaded=%s maxTokens=%d temp=%.2f preview=%s",
         loaded ? "true" : "false", maxTokens, temperature, preview.c_str());

    std::string echo   = promptStr.length() > 80 ? promptStr.substr(0, 80) : promptStr;
    std::string result = "[LLAMA_LOADED_STUB_GENERATE] model_loaded=";
    result += loaded ? "true" : "false";
    result += " echo: " + echo;
    return env->NewStringUTF(result.c_str());
}

// unload(): void
JNIEXPORT void JNICALL
Java_com_kimjiahn_llmexperimentdemo_inference_LlamaNative_nativeUnload(
        JNIEnv * /*env*/, jobject /*thiz*/) {
    LOGI("LLAMA_JNI_NATIVE_UNLOAD: ctx=%p model=%p",
         (void *)g_context, (void *)g_model);
    if (g_context) { llama_free(g_context);     g_context = nullptr; }
    if (g_model)   { llama_model_free(g_model); g_model   = nullptr; }
    LOGI("LLAMA_JNI_NATIVE_UNLOAD: done");
}

// shutdown(): void
JNIEXPORT void JNICALL
Java_com_kimjiahn_llmexperimentdemo_inference_LlamaNative_nativeShutdown(
        JNIEnv * /*env*/, jobject /*thiz*/) {
    LOGI("LLAMA_JNI_NATIVE_SHUTDOWN: ctx=%p model=%p",
         (void *)g_context, (void *)g_model);
    if (g_context) { llama_free(g_context);     g_context = nullptr; }
    if (g_model)   { llama_model_free(g_model); g_model   = nullptr; }
    if (g_backend_initialized.exchange(false)) {
        llama_backend_free();
        LOGI("LLAMA_JNI_NATIVE_SHUTDOWN: llama_backend_free done");
    }
}

} // extern "C"
