// Ponte JNI minimo verso llama.cpp + mtmd: carica un modello visivo, descrive un'immagine, libera.
#include <jni.h>
#include <android/log.h>
#include <dirent.h>
#include <sched.h>
#include <unistd.h>
#include <algorithm>
#include <atomic>
#include <chrono>
#include <fstream>
#include <set>
#include <string>
#include <vector>

#include "llama.h"
#include "ggml-backend.h"
#include "ggml-cpu.h"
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
    ggml_threadpool_t pool = nullptr;
    /** Core usati, dal più veloce; vuoto = si lascia decidere ad Android. */
    std::vector<int> cores;
    /** Core su cui può girare il thread che chiama, prima che llama.cpp lo fissi su uno solo. */
    cpu_set_t affinity{};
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

/** Funzione del modulo CPU, che è caricato a runtime e quindi non si può collegare direttamente. */
template <typename F> F cpu_fn(const char * name) {
    auto * dev = ggml_backend_dev_by_type(GGML_BACKEND_DEVICE_TYPE_CPU);
    return dev ? reinterpret_cast<F>(ggml_backend_reg_get_proc_address(ggml_backend_dev_backend_reg(dev), name)) : nullptr;
}

/** I [n] core più veloci tra quelli concessi; vuoto se non bastano. */
std::vector<int> fastest_cores(const cpu_set_t & allowed, size_t n) {
    std::vector<std::pair<long, int>> all;
    for (int cpu = 0; cpu < CPU_SETSIZE && cpu < GGML_MAX_N_THREADS; cpu++) {
        if (!CPU_ISSET(cpu, &allowed)) continue;
        long freq = 0;
        std::ifstream("/sys/devices/system/cpu/cpu" + std::to_string(cpu) + "/cpufreq/cpuinfo_max_freq") >> freq;
        all.emplace_back(freq, cpu);
    }
    if (all.size() < n) return {};
    std::sort(all.rbegin(), all.rend());
    std::vector<int> cores;
    for (size_t i = 0; i < n; i++) cores.push_back(all[i].second);
    return cores;
}

/**
 * Thread fissi, uno per core. Senza, llama.cpp ricrea i thread a ogni token e Android ne mette più d'uno
 * sullo stesso core: si aspettano a vicenda e la risposta esce anche dieci volte più lenta.
 */
ggml_threadpool_t new_pool(const std::vector<int> & cores) {
    auto create = cpu_fn<decltype(&ggml_threadpool_new)>("ggml_threadpool_new");
    if (!create || cores.empty()) return nullptr;
    auto params = ggml_threadpool_params_default((int) cores.size());
    for (int cpu : cores) params.cpumask[cpu] = true;
    params.strict_cpu = true;
    return create(&params);
}

/** Lega un thread (0 = quello che chiama) a un solo core. */
void pin(pid_t tid, int cpu) {
    cpu_set_t set;
    CPU_ZERO(&set);
    CPU_SET(cpu, &set);
    sched_setaffinity(tid, sizeof(set), &set);
}

/** I thread del processo con lo stesso nome di questo: i suoi figli lo ereditano, gli altri dell'app no. */
std::set<pid_t> own_threads() {
    auto name_of = [](const std::string & tid) {
        std::string name;
        std::getline(std::ifstream("/proc/self/task/" + tid + "/comm"), name);
        return name;
    };
    const std::string mine = name_of(std::to_string(gettid()));
    std::set<pid_t> out;
    if (DIR * dir = opendir("/proc/self/task")) {
        while (auto * e = readdir(dir)) {
            if (e->d_name[0] != '.' && name_of(e->d_name) == mine) out.insert((pid_t) atoi(e->d_name));
        }
        closedir(dir);
    }
    return out;
}

/** Ripristina lo stato salvato da [save_prefix], se è proprio di questo testo. */
bool load_prefix(llama_context * ctx, const mtmd_input_chunk * chunk, const std::string & path) {
    size_t n = 0;
    const llama_token * tokens = mtmd_input_chunk_get_tokens_text(chunk, &n);
    if (access(path.c_str(), R_OK) != 0) return false;
    std::vector<llama_token> saved(n);
    size_t n_saved = 0;
    const size_t read = llama_state_seq_load_file(ctx, path.c_str(), 0, saved.data(), saved.size(), &n_saved);
    if (read > 0 && n_saved == n && std::equal(saved.begin(), saved.end(), tokens)) return true;
    llama_memory_clear(llama_get_memory(ctx), true);
    return false;
}

/** Scrive a parte e poi rinomina: un file a metà (app chiusa, memoria piena) non viene mai letto. */
void save_prefix(llama_context * ctx, const mtmd_input_chunk * chunk, const std::string & path) {
    size_t n = 0;
    const llama_token * tokens = mtmd_input_chunk_get_tokens_text(chunk, &n);
    const std::string part = path + ".part";
    if (llama_state_seq_save_file(ctx, part.c_str(), 0, tokens, n) == 0 || rename(part.c_str(), path.c_str()) != 0) {
        LOGE("istruzioni non salvate");
        remove(part.c_str());
    }
}

void free_session(Session * s) {
    if (!s) return;
    if (s->vision) mtmd_free(s->vision);
    if (s->ctx) llama_free(s->ctx);
    if (s->pool) {
        if (auto release = cpu_fn<decltype(&ggml_threadpool_free)>("ggml_threadpool_free")) release(s->pool);
        // Il thread di Kotlin resta vivo per la prossima etichetta: gli si ridanno tutti i core.
        sched_setaffinity(0, sizeof(s->affinity), &s->affinity);
    }
    if (s->model) llama_model_free(s->model);
    delete s;
}

long long now_ms() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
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
    const long long start = now_ms();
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
    if (sched_getaffinity(0, sizeof(s->affinity), &s->affinity) == 0) {
        s->cores = fastest_cores(s->affinity, nThreads);
        s->pool = new_pool(s->cores);
    }
    if (s->pool) {
        llama_attach_threadpool(s->ctx, s->pool, s->pool);
        // Creare i thread fissi lega anche questo a un core: chi nasce dopo lo erediterebbe.
        sched_setaffinity(0, sizeof(s->affinity), &s->affinity);
    }

    auto vparams = mtmd_context_params_default();
    vparams.use_gpu = false;
    vparams.n_threads = nThreads;
    vparams.print_timings = false;
    vparams.warmup = false;
    vparams.image_max_tokens = imageMaxTokens;
    const auto before = own_threads();
    s->vision = mtmd_init_from_file(to_string(env, mmprojPath).c_str(), s->model, vparams);
    if (s->pool) {
        // Il modulo visivo tiene thread suoi e non accetta quelli fissi: si distribuiscono da qui.
        size_t next = 1;
        for (pid_t tid : own_threads()) if (!before.count(tid)) pin(tid, s->cores[next++ % s->cores.size()]);
        LOGI("thread del modulo visivo distribuiti: %zu", next - 1);
    }
    if (!s->vision || !mtmd_support_vision(s->vision)) { LOGE("proiettore visivo non caricato"); free_session(s); return 0; }
    LOGI("caricamento: %lld ms, %d thread", now_ms() - start, nThreads);
    return reinterpret_cast<jlong>(s);
}

/**
 * [rgb]: immagine RGB 8 bit, width*height*3 byte. [prompt]: testo con il marcatore immagine
 * (mtmd_default_marker) già nel template di chat. [prefixPath]: file in cui tenere lo stato del modello dopo
 * il testo che precede l'immagine (le istruzioni, sempre uguali), per non rileggerlo ogni volta. Ritorna la risposta in UTF-8, o null se errore.
 */
extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_chevino_core_llm_LlmNative_nativeGenerate(JNIEnv * env, jobject, jlong handle, jbyteArray rgb,
                                                   jint width, jint height, jstring prompt, jint maxTokens,
                                                   jstring prefixPath) {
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
    const std::string cache = to_string(env, prefixPath);
    const size_t n_chunks = mtmd_input_chunks_size(chunks);
    const auto n_batch = (int32_t) llama_n_batch(s->ctx);
    for (size_t i = 0; i < n_chunks && rc == 0 && !s->cancel; i++) {
        const long long start = now_ms();
        const auto * chunk = mtmd_input_chunks_get(chunks, i);
        const size_t n_tokens = mtmd_input_chunk_get_n_tokens(chunk);
        if (mtmd_input_chunk_get_type(chunk) == MTMD_INPUT_CHUNK_TYPE_TEXT) {
            const bool prefix = i == 0 && n_chunks > 1;
            if (prefix && load_prefix(s->ctx, chunk, cache)) {
                n_past = (llama_pos) n_tokens;
                LOGI("istruzioni: %zu token dalla cache in %lld ms", n_tokens, now_ms() - start);
                continue;
            }
            rc = mtmd_helper_eval_chunk_single(s->vision, s->ctx, chunk, n_past, 0, n_batch, i + 1 == n_chunks, &n_past);
            if (prefix && rc == 0 && !s->cancel) save_prefix(s->ctx, chunk, cache);
            LOGI("testo: %zu token in %lld ms", n_tokens, now_ms() - start);
            continue;
        }
        // I thread fissi si fermano: altrimenti girano a vuoto sui core del modulo visivo. Ripartono da soli.
        if (s->pool) {
            pin(0, s->cores[0]);
            if (auto pause = cpu_fn<decltype(&ggml_threadpool_pause)>("ggml_threadpool_pause")) pause(s->pool);
        }
        rc = mtmd_encode_chunk(s->vision, chunk);
        const long long encoded = now_ms();
        if (rc == 0) {
            rc = mtmd_helper_decode_image_chunk(s->vision, s->ctx, chunk, mtmd_get_output_embd(s->vision), n_past, 0, n_batch, &n_past, nullptr, nullptr);
        }
        LOGI("immagine: %zu token, codifica %lld ms, lettura %lld ms", n_tokens, encoded - start, now_ms() - encoded);
    }
    mtmd_input_chunks_free(chunks);
    if (rc != 0 || s->cancel) { LOGE("valutazione prompt: %d", rc); return nullptr; }

    const llama_vocab * vocab = llama_model_get_vocab(s->model);
    llama_sampler * sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(sampler, llama_sampler_init_greedy());
    llama_batch_ext * batch = llama_batch_ext_init(s->ctx);

    std::string out;
    char piece[256];
    bool ok = true;
    int generated = 0;
    const long long gen_start = now_ms();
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
        generated++;
        if (llama_process(s->ctx, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) { ok = false; break; }
    }
    LOGI("risposta: %d token in %lld ms", generated, now_ms() - gen_start);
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
