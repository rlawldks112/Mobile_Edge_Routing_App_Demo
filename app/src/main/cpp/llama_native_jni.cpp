#include <jni.h>
#include <string>
#include <vector>
#include <cstdio>
#include <cstring>
#include <atomic>
#include <algorithm>
#include <android/log.h>
#include "llama.h"

#define LOG_TAG "LLAMA_JNI_NATIVE"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)

// Hard cap on generated tokens per call.
// Step Native-3A: raised to 128 to match app-level maxTokens default.
// Absolute ceiling — prevents runaway generation on slow devices.
static constexpr int32_t MAX_GENERATE_TOKENS = 256;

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

// ── init ─────────────────────────────────────────────────────────────────────

JNIEXPORT jstring JNICALL
Java_com_kimjiahn_llmexperimentdemo_inference_LlamaNative_nativeInit(
        JNIEnv *env, jobject /*thiz*/, jstring nativeDir) {
    const char *dir = env->GetStringUTFChars(nativeDir, nullptr);
    LOGI("LLAMA_JNI_NATIVE_BACKEND_INIT: nativeInit nativeDir=%s already=%s",
         dir, g_backend_initialized.load() ? "true" : "false");
    env->ReleaseStringUTFChars(nativeDir, dir);

    if (!g_backend_initialized.exchange(true)) {
        llama_log_set(llama_log_to_android, nullptr);
        llama_backend_init();
        LOGI("LLAMA_JNI_NATIVE_BACKEND_INIT: llama_backend_init done");
    }
    return nullptr;
}

// ── loadModel ────────────────────────────────────────────────────────────────

JNIEXPORT jstring JNICALL
Java_com_kimjiahn_llmexperimentdemo_inference_LlamaNative_nativeLoadModel(
        JNIEnv *env, jobject /*thiz*/,
        jstring modelPath, jint contextSize, jint threadCount) {
    const char *path = env->GetStringUTFChars(modelPath, nullptr);
    LOGI("LLAMA_JNI_NATIVE_LOAD_START: path=%s ctx=%d threads=%d", path, contextSize, threadCount);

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

    if (g_context) { llama_free(g_context);        g_context = nullptr; }
    if (g_model)   { llama_model_free(g_model);    g_model   = nullptr; }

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

    llama_context_params ctx_params  = llama_context_default_params();
    ctx_params.n_ctx                 = (uint32_t)(contextSize > 0 ? contextSize : 2048);
    ctx_params.n_threads             = (int32_t) (threadCount  > 0 ? threadCount : 4);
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
    return nullptr;
}

// ── generate ─────────────────────────────────────────────────────────────────

JNIEXPORT jstring JNICALL
Java_com_kimjiahn_llmexperimentdemo_inference_LlamaNative_nativeGenerate(
        JNIEnv *env, jobject /*thiz*/,
        jstring prompt, jint maxTokens, jfloat /*temperature — greedy in this step*/) {

    const char *p = env->GetStringUTFChars(prompt, nullptr);
    std::string promptStr(p);
    env->ReleaseStringUTFChars(prompt, p);

    // Guard: model + context must be loaded
    if (!g_model || !g_context) {
        LOGE("LLAMA_JNI_NATIVE_GENERATE_ERROR: model/context not loaded");
        return env->NewStringUTF("ERROR: LLAMA_GENERATE_ERROR: model_not_loaded");
    }

    int32_t safeMaxTokens = (maxTokens <= 0)
                            ? 64
                            : std::min((int32_t)maxTokens, MAX_GENERATE_TOKENS);
    uint32_t n_ctx       = llama_n_ctx(g_context);
    const llama_vocab *vocab = llama_model_get_vocab(g_model);

    std::string preview = promptStr.length() > 80
                          ? promptStr.substr(0, 80) + "..."
                          : promptStr;
    LOGI("LLAMA_JNI_NATIVE_GENERATE_START: prompt_len=%zu requestedMaxTokens=%d safeMaxTokens=%d n_ctx=%u",
         promptStr.size(), (int)maxTokens, safeMaxTokens, n_ctx);
    LOGD("LLAMA_JNI_NATIVE_GENERATE_START: prompt_preview=%s", preview.c_str());

    // 1. Tokenize prompt
    std::vector<llama_token> prompt_tokens((int32_t)n_ctx);
    int32_t n_prompt = llama_tokenize(
        vocab,
        promptStr.c_str(), (int32_t)promptStr.size(),
        prompt_tokens.data(), (int32_t)n_ctx,
        /*add_special=*/true,
        /*parse_special=*/false);

    if (n_prompt < 0) {
        LOGE("LLAMA_JNI_NATIVE_TOKENIZE_ERROR: needed_tokens=%d n_ctx=%u", -n_prompt, n_ctx);
        return env->NewStringUTF("ERROR: LLAMA_TOKENIZE_ERROR: prompt too long for context");
    }
    prompt_tokens.resize(n_prompt);
    LOGI("LLAMA_JNI_NATIVE_TOKENIZE_OK: n_prompt_tokens=%d", n_prompt);

    // 2. Ensure prompt + generation fit in context — truncate prompt if needed
    int32_t max_prompt = (int32_t)n_ctx - safeMaxTokens;
    if (max_prompt <= 0) {
        LOGE("LLAMA_JNI_NATIVE_GENERATE_ERROR: n_ctx=%u too small for safeMaxTokens=%d",
             n_ctx, safeMaxTokens);
        return env->NewStringUTF("ERROR: LLAMA_GENERATE_ERROR: context_too_small");
    }
    if (n_prompt > max_prompt) {
        LOGI("LLAMA_JNI_NATIVE_GENERATE_START: truncating prompt %d→%d tokens", n_prompt, max_prompt);
        prompt_tokens.resize(max_prompt);
        n_prompt = max_prompt;
    }

    // 3. Clear KV cache so each generate() call is independent
    llama_memory_clear(llama_get_memory(g_context), /*data=*/false);

    // 4. Greedy sampler (no llama-common needed — built into llama core)
    llama_sampler *smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(smpl, llama_sampler_init_greedy());

    // 5. Decode prompt
    LOGI("LLAMA_JNI_NATIVE_PROMPT_DECODE_START: n_prompt=%d", n_prompt);
    {
        llama_batch batch = llama_batch_get_one(prompt_tokens.data(), n_prompt);
        int32_t ret = llama_decode(g_context, batch);
        if (ret != 0) {
            llama_sampler_free(smpl);
            LOGE("LLAMA_JNI_NATIVE_PROMPT_DECODE_ERROR: ret=%d", ret);
            std::string err = "ERROR: LLAMA_DECODE_ERROR: prompt decode failed ret=";
            err += std::to_string(ret);
            return env->NewStringUTF(err.c_str());
        }
    }

    // 6. Token generation loop
    std::string generated;
    int32_t n_generated = 0;
    for (int i = 0; i < safeMaxTokens; i++) {
        llama_token new_token = llama_sampler_sample(smpl, g_context, -1);
        llama_sampler_accept(smpl, new_token);

        if (llama_vocab_is_eog(vocab, new_token)) {
            LOGI("LLAMA_JNI_NATIVE_GENERATION_TOKEN: EOS/EOG hit i=%d", i);
            break;
        }

        char piece[256] = {};
        int piece_len = llama_token_to_piece(vocab, new_token, piece, (int32_t)sizeof(piece) - 1,
                                             /*lstrip=*/0, /*special=*/false);
        if (piece_len > 0) {
            generated.append(piece, piece_len);
        }
        n_generated++;
        LOGD("LLAMA_JNI_NATIVE_GENERATION_TOKEN: i=%d token=%d piece_len=%d", i, new_token, piece_len);

        // Decode the newly generated token to update KV cache for next sample
        llama_batch nb = llama_batch_get_one(&new_token, 1);
        int32_t ret = llama_decode(g_context, nb);
        if (ret != 0) {
            LOGE("LLAMA_JNI_NATIVE_PROMPT_DECODE_ERROR: gen loop ret=%d at i=%d", ret, i);
            break;
        }
    }

    llama_sampler_free(smpl);

    std::string genPreview = generated.size() > 80
                             ? generated.substr(0, 80) + "..."
                             : generated;
    LOGI("LLAMA_JNI_NATIVE_GENERATE_DONE: n_generated=%d text_len=%zu requestedMaxTokens=%d safeMaxTokens=%d preview=%s",
         n_generated, (int)generated.size(), (int)maxTokens, safeMaxTokens, genPreview.c_str());

    // Return plain generated text — no prefix.
    // Caller (DummyLocalEngine) detects "ERROR:" prefix for failures.
    return env->NewStringUTF(generated.c_str());
}

// ── unload ───────────────────────────────────────────────────────────────────

JNIEXPORT void JNICALL
Java_com_kimjiahn_llmexperimentdemo_inference_LlamaNative_nativeUnload(
        JNIEnv * /*env*/, jobject /*thiz*/) {
    LOGI("LLAMA_JNI_NATIVE_UNLOAD: ctx=%p model=%p",
         (void *)g_context, (void *)g_model);
    if (g_context) { llama_free(g_context);        g_context = nullptr; }
    if (g_model)   { llama_model_free(g_model);    g_model   = nullptr; }
    LOGI("LLAMA_JNI_NATIVE_UNLOAD: done");
}

// ── shutdown ─────────────────────────────────────────────────────────────────

JNIEXPORT void JNICALL
Java_com_kimjiahn_llmexperimentdemo_inference_LlamaNative_nativeShutdown(
        JNIEnv * /*env*/, jobject /*thiz*/) {
    LOGI("LLAMA_JNI_NATIVE_SHUTDOWN: ctx=%p model=%p",
         (void *)g_context, (void *)g_model);
    if (g_context) { llama_free(g_context);        g_context = nullptr; }
    if (g_model)   { llama_model_free(g_model);    g_model   = nullptr; }
    if (g_backend_initialized.exchange(false)) {
        llama_backend_free();
        LOGI("LLAMA_JNI_NATIVE_SHUTDOWN: llama_backend_free done");
    }
}

} // extern "C"
