// Ponte JNI minimo verso llama.cpp + mtmd: carica un modello visivo, descrive un'immagine, libera.
#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <string>
#include <vector>

#include "llama.h"
#include "ggml-backend.h"
#include "mtmd.h"
#include "mtmd-helper.h"

#define TAG "ChevinoLlm"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {

struct Session {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    mtmd_context * vision = nullptr;
    std::atomic<bool> cancel{false};
};

void log_cb(ggml_log_level level, const char * text, void *) {
    if (level >= GGML_LOG_LEVEL_WARN) __android_log_print(ANDROID_LOG_WARN, TAG, "%s", text);
}

std::string to_string(JNIEnv * env, jstring s) {
    const char * c = env->GetStringUTFChars(s, nullptr);
    std::string out(c);
    env->ReleaseStringUTFChars(s, c);
    return out;
}

void free_session(Session * s) {
    if (!s) return;
    if (s->vision) mtmd_free(s->vision);
    if (s->ctx) llama_free(s->ctx);
    if (s->model) llama_model_free(s->model);
    delete s;
}

bool abort_cb(void * data) {
    return static_cast<Session *>(data)->cancel.load();
}

/** Converte in UTF-8 valido per NewStringUTF (che vuole "modified UTF-8"): via byte[] → String in Kotlin. */
jbyteArray to_bytes(JNIEnv * env, const std::string & s) {
    jbyteArray arr = env->NewByteArray((jsize) s.size());
    env->SetByteArrayRegion(arr, 0, (jsize) s.size(), reinterpret_cast<const jbyte *>(s.data()));
    return arr;
}

} // namespace

extern "C" JNIEXPORT void JNICALL
Java_app_chevino_core_llm_LlmNative_nativeInit(JNIEnv * env, jobject, jstring libDir) {
    llama_log_set(log_cb, nullptr);
    mtmd_helper_log_set(log_cb, nullptr);
    ggml_backend_load_all_from_path(to_string(env, libDir).c_str());
    llama_backend_init();
}

extern "C" JNIEXPORT jlong JNICALL
Java_app_chevino_core_llm_LlmNative_nativeLoad(JNIEnv * env, jobject, jstring modelPath, jstring mmprojPath,
                                               jint nThreads, jint nCtx, jint imageMaxTokens) {
    auto * s = new Session();
    auto mparams = llama_model_default_params();
    s->model = llama_model_load_from_file(to_string(env, modelPath).c_str(), mparams);
    if (!s->model) { LOGE("modello non caricato"); free_session(s); return 0; }

    auto cparams = llama_context_default_params();
    cparams.n_ctx = nCtx;
    cparams.n_batch = 512;
    cparams.n_threads = nThreads;
    cparams.n_threads_batch = nThreads;
    s->ctx = llama_init_from_model(s->model, cparams);
    if (!s->ctx) { LOGE("contesto non creato"); free_session(s); return 0; }
    llama_set_abort_callback(s->ctx, abort_cb, s);

    auto vparams = mtmd_context_params_default();
    vparams.use_gpu = false;
    vparams.n_threads = nThreads;
    vparams.print_timings = false;
    vparams.warmup = false;
    vparams.image_max_tokens = imageMaxTokens;
    s->vision = mtmd_init_from_file(to_string(env, mmprojPath).c_str(), s->model, vparams);
    if (!s->vision || !mtmd_support_vision(s->vision)) { LOGE("proiettore visivo non caricato"); free_session(s); return 0; }
    return reinterpret_cast<jlong>(s);
}

/**
 * [rgb]: immagine RGB 8 bit, width*height*3 byte. [prompt]: testo con il marcatore immagine
 * (mtmd_default_marker) già nel template di chat. Ritorna la risposta in UTF-8, o null se errore.
 */
extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_chevino_core_llm_LlmNative_nativeGenerate(JNIEnv * env, jobject, jlong handle, jbyteArray rgb,
                                                   jint width, jint height, jstring prompt, jint maxTokens) {
    auto * s = reinterpret_cast<Session *>(handle);
    if (!s) return nullptr;
    s->cancel = false;
    llama_memory_clear(llama_get_memory(s->ctx), true);

    std::vector<unsigned char> pixels(env->GetArrayLength(rgb));
    env->GetByteArrayRegion(rgb, 0, (jsize) pixels.size(), reinterpret_cast<jbyte *>(pixels.data()));
    if ((size_t) width * height * 3 != pixels.size()) { LOGE("dimensioni immagine errate"); return nullptr; }
    mtmd_bitmap * bitmap = mtmd_bitmap_init(width, height, pixels.data());

    std::string text = to_string(env, prompt);
    mtmd_input_text input{text.c_str(), text.size(), true, true};
    mtmd_input_chunks * chunks = mtmd_input_chunks_init();
    const mtmd_bitmap * bitmaps[] = {bitmap};
    int32_t rc = mtmd_tokenize(s->vision, chunks, &input, bitmaps, 1);
    mtmd_bitmap_free(bitmap);
    if (rc != 0) { LOGE("tokenize: %d", rc); mtmd_input_chunks_free(chunks); return nullptr; }

    llama_pos n_past = 0;
    rc = mtmd_helper_eval_chunks(s->vision, s->ctx, chunks, 0, 0, (int32_t) llama_n_batch(s->ctx), true, &n_past);
    mtmd_input_chunks_free(chunks);
    if (rc != 0 || s->cancel) { LOGE("valutazione prompt: %d", rc); return nullptr; }

    const llama_vocab * vocab = llama_model_get_vocab(s->model);
    llama_sampler * sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(sampler, llama_sampler_init_greedy());
    llama_batch_ext * batch = llama_batch_ext_init(s->ctx);

    std::string out;
    char piece[256];
    bool ok = true;
    for (int i = 0; i < maxTokens && !s->cancel; i++) {
        llama_token tok = llama_sampler_sample(sampler, s->ctx, -1);
        if (llama_vocab_is_eog(vocab, tok)) break;
        int n = llama_token_to_piece(vocab, tok, piece, sizeof(piece), 0, false);
        if (n > 0) out.append(piece, n);
        // Basta la prima chiusura del JSON: inutile generare oltre.
        if (out.find('}') != std::string::npos && out.find('{') != std::string::npos) {
            int depth = 0;
            bool closed = false;
            for (char c : out) {
                if (c == '{') depth++;
                else if (c == '}' && --depth == 0) { closed = true; break; }
            }
            if (closed) break;
        }
        llama_batch_ext_clear(batch);
        int32_t idx = llama_batch_ext_add_token(batch, 0, tok);
        llama_batch_ext_set_pos(batch, idx, &n_past);
        llama_batch_ext_set_output_logits(batch, idx, true);
        n_past++;
        if (llama_process(s->ctx, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) { ok = false; break; }
    }
    llama_batch_ext_free(batch);
    llama_sampler_free(sampler);
    if (!ok || s->cancel) return nullptr;
    return to_bytes(env, out);
}

extern "C" JNIEXPORT void JNICALL
Java_app_chevino_core_llm_LlmNative_nativeCancel(JNIEnv *, jobject, jlong handle) {
    auto * s = reinterpret_cast<Session *>(handle);
    if (s) s->cancel = true;
}

extern "C" JNIEXPORT void JNICALL
Java_app_chevino_core_llm_LlmNative_nativeFree(JNIEnv *, jobject, jlong handle) {
    free_session(reinterpret_cast<Session *>(handle));
}

/** Quanti dispositivi di calcolo sono stati caricati (0 = nessun modulo CPU trovato). */
extern "C" JNIEXPORT jint JNICALL
Java_app_chevino_core_llm_LlmNative_nativeDeviceCount(JNIEnv *, jobject) {
    return (jint) ggml_backend_dev_count();
}

extern "C" JNIEXPORT jstring JNICALL
Java_app_chevino_core_llm_LlmNative_nativeMarker(JNIEnv * env, jobject) {
    return env->NewStringUTF(mtmd_default_marker());
}
