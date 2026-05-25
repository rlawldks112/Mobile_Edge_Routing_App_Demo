#include <jni.h>
#include <string>
#include <cstdio>
#include <android/log.h>

#define LOG_TAG "LLAMA_JNI_NATIVE"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)

extern "C" {

// init(nativeDir: String): String?
// Returns null on success.
JNIEXPORT jstring JNICALL
Java_com_kimjiahn_llmexperimentdemo_inference_LlamaNative_nativeInit(
        JNIEnv *env, jobject /*thiz*/, jstring nativeDir) {
    const char *dir = env->GetStringUTFChars(nativeDir, nullptr);
    LOGI("DEBUG_LLAMA_NATIVE_INIT: nativeInit called nativeDir=%s", dir);
    env->ReleaseStringUTFChars(nativeDir, dir);
    return nullptr; // null = success
}

// loadModel(modelPath, contextSize, threadCount): String?
// Returns null if file exists (stub "load" success), error string otherwise.
JNIEXPORT jstring JNICALL
Java_com_kimjiahn_llmexperimentdemo_inference_LlamaNative_nativeLoadModel(
        JNIEnv *env, jobject /*thiz*/,
        jstring modelPath, jint contextSize, jint threadCount) {
    const char *path = env->GetStringUTFChars(modelPath, nullptr);
    LOGI("DEBUG_LLAMA_NATIVE_LOAD_MODEL: nativeLoadModel path=%s ctx=%d threads=%d",
         path, contextSize, threadCount);

    FILE *f = fopen(path, "rb");
    if (f == nullptr) {
        LOGE("DEBUG_LLAMA_NATIVE_LOAD_MODEL: file not found: %s", path);
        std::string err = std::string("NATIVE_FILE_NOT_FOUND: ") + path;
        env->ReleaseStringUTFChars(modelPath, path);
        return env->NewStringUTF(err.c_str());
    }
    fclose(f);
    LOGI("DEBUG_LLAMA_NATIVE_LOAD_MODEL: file exists OK, stub load success path=%s", path);
    env->ReleaseStringUTFChars(modelPath, path);
    return nullptr; // null = success
}

// generate(prompt, maxTokens, temperature): String
// Returns a stub response — real llama.cpp generate in Step Native-2.
JNIEXPORT jstring JNICALL
Java_com_kimjiahn_llmexperimentdemo_inference_LlamaNative_nativeGenerate(
        JNIEnv *env, jobject /*thiz*/,
        jstring prompt, jint maxTokens, jfloat temperature) {
    const char *p = env->GetStringUTFChars(prompt, nullptr);
    std::string promptStr(p);
    env->ReleaseStringUTFChars(prompt, p);

    std::string preview = promptStr.length() > 60
                          ? promptStr.substr(0, 60) + "..."
                          : promptStr;
    LOGI("DEBUG_LLAMA_NATIVE_GENERATE: nativeGenerate maxTokens=%d temp=%.2f preview=%s",
         maxTokens, temperature, preview.c_str());

    std::string echo = promptStr.length() > 80 ? promptStr.substr(0, 80) : promptStr;
    std::string result = "[NATIVE_STUB_GENERATE] echo: " + echo;
    return env->NewStringUTF(result.c_str());
}

// unload(): void
JNIEXPORT void JNICALL
Java_com_kimjiahn_llmexperimentdemo_inference_LlamaNative_nativeUnload(
        JNIEnv * /*env*/, jobject /*thiz*/) {
    LOGI("DEBUG_LLAMA_NATIVE_UNLOAD: nativeUnload called");
}

// shutdown(): void
JNIEXPORT void JNICALL
Java_com_kimjiahn_llmexperimentdemo_inference_LlamaNative_nativeShutdown(
        JNIEnv * /*env*/, jobject /*thiz*/) {
    LOGI("DEBUG_LLAMA_NATIVE_SHUTDOWN: nativeShutdown called");
}

} // extern "C"
