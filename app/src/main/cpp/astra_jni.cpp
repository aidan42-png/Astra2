#include <jni.h>
#include <string>
#include <vector>
#include <cstring>
#include <algorithm>
#include <thread>
#include "llama.h"

static llama_model* model = nullptr;
static llama_context* ctx = nullptr;

static jstring toJavaString(JNIEnv* env, const std::string& input) {
    std::vector<jchar> utf16;
    utf16.reserve(input.size());
    size_t i = 0;
    while (i < input.size()) {
        unsigned char c = static_cast<unsigned char>(input[i]);
        uint32_t cp = 0xFFFD;
        size_t count = 1;
        if (c < 0x80) cp = c;
        else if ((c & 0xE0) == 0xC0 && i + 1 < input.size()) {
            cp = ((c & 0x1F) << 6) | (static_cast<unsigned char>(input[i + 1]) & 0x3F); count = 2;
        } else if ((c & 0xF0) == 0xE0 && i + 2 < input.size()) {
            cp = ((c & 0x0F) << 12) | ((static_cast<unsigned char>(input[i + 1]) & 0x3F) << 6) |
                 (static_cast<unsigned char>(input[i + 2]) & 0x3F); count = 3;
        } else if ((c & 0xF8) == 0xF0 && i + 3 < input.size()) {
            cp = ((c & 0x07) << 18) | ((static_cast<unsigned char>(input[i + 1]) & 0x3F) << 12) |
                 ((static_cast<unsigned char>(input[i + 2]) & 0x3F) << 6) |
                 (static_cast<unsigned char>(input[i + 3]) & 0x3F); count = 4;
        }
        i += count;
        if (cp <= 0xFFFF) utf16.push_back(static_cast<jchar>(cp));
        else if (cp <= 0x10FFFF) {
            cp -= 0x10000;
            utf16.push_back(static_cast<jchar>(0xD800 + (cp >> 10)));
            utf16.push_back(static_cast<jchar>(0xDC00 + (cp & 0x3FF)));
        } else utf16.push_back(static_cast<jchar>(0xFFFD));
    }
    return env->NewString(utf16.data(), static_cast<jsize>(utf16.size()));
}

extern "C" JNIEXPORT jstring JNICALL
Java_ai_astra_app_NativeLlama_load(JNIEnv* env, jobject, jstring path) {
    if (!path) return toJavaString(env, "ASTRA_LOAD_ERROR: Model path was empty.");
    const char* p = env->GetStringUTFChars(path, nullptr);
    if (!p) return toJavaString(env, "ASTRA_LOAD_ERROR: Android could not read the model path.");

    if (ctx) { llama_free(ctx); ctx = nullptr; }
    if (model) { llama_model_free(model); model = nullptr; }

    llama_backend_init();
    llama_model_params mp = llama_model_default_params();
    // Prefer Adreno OpenCL offload. If GPU allocation fails, retry on CPU.
    mp.n_gpu_layers = 99;
    model = llama_model_load_from_file(p, mp);
    bool gpuOffload = model != nullptr;
    if (!model) {
        mp.n_gpu_layers = 0;
        model = llama_model_load_from_file(p, mp);
    }
    if (!model) {
        env->ReleaseStringUTFChars(path, p);
        return toJavaString(env, "ASTRA_LOAD_ERROR: llama.cpp could not load this GGUF. Check model architecture, file integrity, and available RAM.");
    }

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = 2048;
    cp.n_batch = 512;
    cp.n_ubatch = 128;
    const unsigned int cores = std::thread::hardware_concurrency();
    cp.n_threads = std::max(2, std::min(8, static_cast<int>(cores == 0 ? 6 : cores)));
    cp.n_threads_batch = cp.n_threads;
    ctx = llama_init_from_model(model, cp);
    if (!ctx && gpuOffload) {
        // GPU weights may load while GPU compute buffers do not; retry on CPU.
        llama_model_free(model);
        model = nullptr;
        mp.n_gpu_layers = 0;
        model = llama_model_load_from_file(p, mp);
        if (model) ctx = llama_init_from_model(model, cp);
        gpuOffload = false;
    }
    env->ReleaseStringUTFChars(path, p);
    if (!ctx) {
        if (model) llama_model_free(model);
        model = nullptr;
        return toJavaString(env, "ASTRA_LOAD_ERROR: Model weights loaded but inference context could not be created. Available RAM may be insufficient.");
    }
    return toJavaString(env, gpuOffload ? "OK_GPU" : "OK_CPU");
}

extern "C" JNIEXPORT jstring JNICALL
Java_ai_astra_app_NativeLlama_generate(JNIEnv* env, jobject, jstring prompt, jint maxTokens, jobject callback) {
    if (!ctx || !model) return toJavaString(env, "ASTRA_NATIVE_ERROR: No loaded model/context. Load the model again.");
    if (!prompt) return toJavaString(env, "ASTRA_NATIVE_ERROR: Message was empty.");

    const char* p = env->GetStringUTFChars(prompt, nullptr);
    if (!p) return toJavaString(env, "ASTRA_NATIVE_ERROR: Could not read the message from Android.");

    // Format with the exact chat template embedded in this GGUF model.
    llama_chat_message message = {"user", p};
    const char* chatTemplate = llama_model_chat_template(model, nullptr);
    if (!chatTemplate || !*chatTemplate) chatTemplate = "chatml";
    std::vector<char> formatted(std::max<size_t>(4096, std::strlen(p) * 4 + 1024));
    int32_t formattedBytes = llama_chat_apply_template(
        chatTemplate, &message, 1, true, formatted.data(), static_cast<int32_t>(formatted.size()));
    if (formattedBytes < 0) {
        env->ReleaseStringUTFChars(prompt, p);
        return toJavaString(env, "ASTRA_NATIVE_ERROR: Embedded GGUF chat template is unsupported by this llama.cpp build.");
    }
    if (static_cast<size_t>(formattedBytes) >= formatted.size()) {
        formatted.resize(static_cast<size_t>(formattedBytes) + 1);
        formattedBytes = llama_chat_apply_template(
            chatTemplate, &message, 1, true, formatted.data(), static_cast<int32_t>(formatted.size()));
    }
    env->ReleaseStringUTFChars(prompt, p);
    if (formattedBytes <= 0 || static_cast<size_t>(formattedBytes) >= formatted.size()) {
        return toJavaString(env, "ASTRA_NATIVE_ERROR: Chat template returned an invalid prompt length.");
    }

    const std::string chatPrompt(formatted.data(), static_cast<size_t>(formattedBytes));
    const llama_vocab* vocab = llama_model_get_vocab(model);
    const int promptBytes = static_cast<int>(chatPrompt.size());
    int needed = llama_tokenize(vocab, chatPrompt.c_str(), promptBytes, nullptr, 0, true, true);
    if (needed >= 0) return toJavaString(env, "ASTRA_NATIVE_ERROR: Tokenizer could not calculate the prompt token count.");
    std::vector<llama_token> toks(static_cast<size_t>(-needed));
    int n = llama_tokenize(vocab, chatPrompt.c_str(), promptBytes, toks.data(), static_cast<int>(toks.size()), true, true);
    if (n <= 0) return toJavaString(env, "ASTRA_NATIVE_ERROR: Tokenizer returned zero or invalid prompt tokens.");
    const uint32_t contextSize = llama_n_ctx(ctx);
    if (static_cast<uint32_t>(n) >= contextSize) {
        return toJavaString(env, "ASTRA_NATIVE_ERROR: Message exceeds the 2048-token context.");
    }

    llama_memory_clear(llama_get_memory(ctx), true);
    llama_batch batch = llama_batch_init(n, 0, 1);
    for (int i = 0; i < n; ++i) {
        batch.token[i] = toks[i];
        batch.pos[i] = i;
        batch.n_seq_id[i] = 1;
        batch.seq_id[i][0] = 0;
        batch.logits[i] = (i == n - 1);
    }
    batch.n_tokens = n;
    if (llama_decode(ctx, batch) != 0) {
        llama_batch_free(batch);
        return toJavaString(env, "ASTRA_NATIVE_ERROR: Prompt evaluation failed during llama_decode.");
    }

    jclass callbackClass = callback ? env->GetObjectClass(callback) : nullptr;
    jmethodID onToken = callbackClass ? env->GetMethodID(callbackClass, "onToken", "(Ljava/lang/String;)V") : nullptr;
    std::string out;
    llama_sampler* sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(sampler, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    // Keep the native cap aligned with the Kotlin request; Qwen reasoning can consume hundreds of tokens before its final answer.
    const int limit = std::max(0, std::min({static_cast<int>(maxTokens), 1024, static_cast<int>(contextSize) - n}));
    bool decodeFailed = false;

    // The prompt batch is no longer needed after its first decode. Allocate one
    // single-token batch once and reuse it for every generated token instead of
    // freeing and reallocating native batch buffers on every iteration.
    llama_batch_free(batch);
    batch = llama_batch_init(1, 0, 1);
    for (int i = 0; i < limit; ++i) {
        llama_token token = llama_sampler_sample(sampler, ctx, -1);
        if (llama_vocab_is_eog(vocab, token)) break;
        char piece[512];
        int len = llama_token_to_piece(vocab, token, piece, sizeof(piece), 0, true);
        if (len > 0) out.append(piece, static_cast<size_t>(len));

        // Publish cumulative text periodically so the response panel updates during generation.
        if (onToken && (i % 4 == 3 || i == limit - 1)) {
            jstring partial = toJavaString(env, out);
            env->CallVoidMethod(callback, onToken, partial);
            env->DeleteLocalRef(partial);
            if (env->ExceptionCheck()) {
                env->ExceptionClear();
                break;
            }
        }

        batch.token[0] = token;
        batch.pos[0] = n + i;
        batch.n_seq_id[0] = 1;
        batch.seq_id[0][0] = 0;
        batch.logits[0] = true;
        batch.n_tokens = 1;
        if (llama_decode(ctx, batch) != 0) { decodeFailed = true; break; }
    }
    llama_batch_free(batch);
    llama_sampler_free(sampler);
    if (callbackClass) env->DeleteLocalRef(callbackClass);
    if (decodeFailed) return toJavaString(env, "ASTRA_NATIVE_ERROR: llama_decode failed during token generation. This may indicate memory pressure or a backend error.");
    if (out.empty()) return toJavaString(env, "ASTRA_NATIVE_ERROR: Model generated no text tokens. Check the GGUF chat template and end-of-generation behavior.");
    return toJavaString(env, out);
}
