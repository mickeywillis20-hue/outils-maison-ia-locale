// Pont JNI entre l'application Android et le moteur llama.cpp.
// Toutes les chaînes passent en octets UTF-8 (jbyteArray) pour éviter
// les problèmes d'encodage des emojis avec les chaînes JNI classiques.

#include <jni.h>
#include <android/log.h>
#include <llama.h>

#include <algorithm>
#include <cstdint>
#include <cstring>
#include <string>
#include <vector>

#define TAG "JuluLlama"

struct Session {
    llama_model * model = nullptr;
    const llama_vocab * vocab = nullptr;
    int nThreads = 4;
    int nCtx = 4096;
};

static std::string toStdString(JNIEnv * env, jbyteArray arr) {
    if (arr == nullptr) return std::string();
    jsize n = env->GetArrayLength(arr);
    std::string out((size_t) n, '\0');
    if (n > 0) {
        env->GetByteArrayRegion(arr, 0, n, reinterpret_cast<jbyte *>(&out[0]));
    }
    return out;
}

static jbyteArray toJByteArray(JNIEnv * env, const std::string & s) {
    jbyteArray arr = env->NewByteArray((jsize) s.size());
    if (arr != nullptr && !s.empty()) {
        env->SetByteArrayRegion(arr, 0, (jsize) s.size(),
                                reinterpret_cast<const jbyte *>(s.data()));
    }
    return arr;
}

static void logCallback(ggml_log_level level, const char * text, void * /* user */) {
    if (level >= GGML_LOG_LEVEL_ERROR) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "%s", text);
    }
}

// Longueur du plus long préfixe UTF-8 complet. Un caractère coupé à la fin
// est gardé pour le morceau suivant.
static size_t completeUtf8Prefix(const std::string & s) {
    size_t n = s.size();
    if (n == 0) return 0;
    size_t i = n;
    int cont = 0;
    while (i > 0 && cont < 4) {
        --i;
        unsigned char c = (unsigned char) s[i];
        if ((c & 0xC0) != 0x80) {
            int need = 1;
            if ((c & 0x80) == 0x00) need = 1;
            else if ((c & 0xE0) == 0xC0) need = 2;
            else if ((c & 0xF0) == 0xE0) need = 3;
            else if ((c & 0xF8) == 0xF0) need = 4;
            else return n; // octet invalide : on envoie tout
            size_t avail = n - i;
            if (avail < (size_t) need) return i; // caractère incomplet
            return n;
        }
        ++cont;
    }
    return n;
}

static void emitPiece(JNIEnv * env, jobject callback, jmethodID onToken, const std::string & piece) {
    if (piece.empty()) return;
    jbyteArray arr = toJByteArray(env, piece);
    if (arr != nullptr) {
        env->CallVoidMethod(callback, onToken, arr);
        env->DeleteLocalRef(arr);
    }
}

extern "C" JNIEXPORT jint JNI_OnLoad(JavaVM * /* vm */, void * /* reserved */) {
    llama_log_set(logCallback, nullptr);
    llama_backend_init();
    return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT jlong JNICALL
Java_fr_outilsmaison_ialocale_LlamaBridge_loadModel(
        JNIEnv * env, jobject /* thiz */, jbyteArray jpath,
        jint nThreads, jint nCtx, jint nGpuLayers) {
    std::string path = toStdString(env, jpath);
    if (path.empty()) return 0;

    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = nGpuLayers;
    mparams.use_mmap = true;
    mparams.use_mlock = false;

    llama_model * model = llama_model_load_from_file(path.c_str(), mparams);
    if (model == nullptr) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "Chargement impossible : %s", path.c_str());
        return 0;
    }

    Session * s = new Session();
    s->model = model;
    s->vocab = llama_model_get_vocab(model);
    s->nThreads = nThreads < 1 ? 4 : (int) nThreads;
    s->nCtx = nCtx < 512 ? 4096 : (int) nCtx;
    if (s->vocab == nullptr) {
        llama_model_free(model);
        delete s;
        return 0;
    }
    __android_log_print(ANDROID_LOG_INFO, TAG, "Modèle chargé (threads=%d, ctx=%d)", s->nThreads, s->nCtx);
    return (jlong) (intptr_t) s;
}

extern "C" JNIEXPORT void JNICALL
Java_fr_outilsmaison_ialocale_LlamaBridge_freeModel(
        JNIEnv * /* env */, jobject /* thiz */, jlong handle) {
    Session * s = reinterpret_cast<Session *>((intptr_t) handle);
    if (s == nullptr) return;
    if (s->model != nullptr) {
        llama_model_free(s->model);
    }
    delete s;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_fr_outilsmaison_ialocale_LlamaBridge_getChatTemplate(
        JNIEnv * env, jobject /* thiz */, jlong handle) {
    Session * s = reinterpret_cast<Session *>((intptr_t) handle);
    if (s == nullptr || s->model == nullptr) return toJByteArray(env, "");
    std::vector<char> buf(32768, 0);
    int32_t n = llama_model_meta_val_str(s->model, "tokenizer.chat_template", buf.data(), buf.size());
    if (n < 0) return toJByteArray(env, "");
    buf[buf.size() - 1] = '\0';
    return toJByteArray(env, std::string(buf.data()));
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_fr_outilsmaison_ialocale_LlamaBridge_applyTemplate(
        JNIEnv * env, jobject /* thiz */, jbyteArray jtemplate,
        jobjectArray jroles, jobjectArray jcontents) {
    std::string tmpl = toStdString(env, jtemplate);
    jsize n = jroles == nullptr ? 0 : env->GetArrayLength(jroles);
    if (n <= 0) return toJByteArray(env, "");

    std::vector<std::string> roles((size_t) n);
    std::vector<std::string> contents((size_t) n);
    for (jsize i = 0; i < n; ++i) {
        jbyteArray r = (jbyteArray) env->GetObjectArrayElement(jroles, i);
        jbyteArray c = (jbyteArray) env->GetObjectArrayElement(jcontents, i);
        roles[(size_t) i] = toStdString(env, r);
        contents[(size_t) i] = toStdString(env, c);
        if (r != nullptr) env->DeleteLocalRef(r);
        if (c != nullptr) env->DeleteLocalRef(c);
    }

    std::vector<llama_chat_message> msgs((size_t) n);
    for (jsize i = 0; i < n; ++i) {
        msgs[(size_t) i].role = roles[(size_t) i].c_str();
        msgs[(size_t) i].content = contents[(size_t) i].c_str();
    }

    const char * t = tmpl.empty() ? nullptr : tmpl.c_str();
    int32_t need = llama_chat_apply_template(t, msgs.data(), (size_t) n, true, nullptr, 0);
    if (need <= 0) return toJByteArray(env, "");

    std::vector<char> out((size_t) need + 1, 0);
    int32_t got = llama_chat_apply_template(t, msgs.data(), (size_t) n, true, out.data(), (int32_t) out.size());
    if (got <= 0) return toJByteArray(env, "");
    out[(size_t) got] = '\0';
    return toJByteArray(env, std::string(out.data()));
}

extern "C" JNIEXPORT jint JNICALL
Java_fr_outilsmaison_ialocale_LlamaBridge_generate(
        JNIEnv * env, jobject /* thiz */, jlong handle, jbyteArray jprompt,
        jint maxTokens, jfloat temperature, jfloat topP, jint seed, jobject callback) {
    Session * s = reinterpret_cast<Session *>((intptr_t) handle);
    if (s == nullptr || s->model == nullptr || callback == nullptr) return -1;

    jclass cbClass = env->GetObjectClass(callback);
    jmethodID onToken = env->GetMethodID(cbClass, "onToken", "([B)V");
    jmethodID isStop = env->GetMethodID(cbClass, "isStopRequested", "()Z");
    if (onToken == nullptr || isStop == nullptr) return -1;

    auto stopRequested = [&]() -> bool {
        return env->CallBooleanMethod(callback, isStop) == JNI_TRUE;
    };

    std::string prompt = toStdString(env, jprompt);
    const llama_vocab * vocab = s->vocab;
    const int n_ctx = s->nCtx;

    // 1. Découpage du prompt en jetons.
    std::vector<llama_token> tokens;
    {
        int32_t need = -llama_tokenize(vocab, prompt.c_str(), (int32_t) prompt.size(),
                                       nullptr, 0, true, true);
        if (need <= 0) need = 16;
        tokens.resize((size_t) need);
        int32_t got = llama_tokenize(vocab, prompt.c_str(), (int32_t) prompt.size(),
                                     tokens.data(), (int32_t) tokens.size(), true, true);
        if (got < 0) return -2;
        tokens.resize((size_t) got);
    }
    if (tokens.empty()) return -2;

    // 2. On garde de la place pour la réponse, on coupe le début du prompt si besoin.
    int maxOut = maxTokens < 1 ? 1 : (int) maxTokens;
    if (maxOut > n_ctx - 256) maxOut = n_ctx - 256;
    if (maxOut < 1) return -2;
    const int maxPrompt = n_ctx - maxOut;
    if ((int) tokens.size() > maxPrompt) {
        std::vector<llama_token> kept;
        kept.reserve((size_t) maxPrompt);
        kept.push_back(tokens[0]);
        const int keep = maxPrompt - 1;
        kept.insert(kept.end(), tokens.end() - keep, tokens.end());
        tokens.swap(kept);
    }

    // 3. Contexte de travail (créé pour chaque réponse, libéré à la fin).
    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = (uint32_t) n_ctx;
    cparams.n_batch = 512;
    cparams.n_ubatch = 512;
    cparams.n_threads = s->nThreads;
    cparams.n_threads_batch = s->nThreads;
    llama_context * ctx = llama_init_from_model(s->model, cparams);
    if (ctx == nullptr) return -3;

    llama_batch batch = llama_batch_init(512, 0, 1);

    auto decodeChunk = [&](llama_token * ids, int n, int posStart, bool logitsOnLast) -> bool {
        batch.n_tokens = n;
        for (int i = 0; i < n; ++i) {
            batch.token[i] = ids[i];
            batch.pos[i] = posStart + i;
            batch.n_seq_id[i] = 1;
            batch.seq_id[i][0] = 0;
            batch.logits[i] = (logitsOnLast && i == n - 1) ? 1 : 0;
        }
        return llama_decode(ctx, batch) == 0;
    };

    bool ok = true;
    bool aborted = false;
    const int total = (int) tokens.size();
    {
        int offset = 0;
        while (offset < total) {
            if (stopRequested()) { aborted = true; break; }
            const int n = std::min(512, total - offset);
            const bool last = (offset + n) == total;
            if (!decodeChunk(tokens.data() + offset, n, offset, last)) { ok = false; break; }
            offset += n;
        }
    }

    int pos = total;
    int generated = 0;
    llama_sampler * smpl = nullptr;

    if (ok && !aborted) {
        llama_sampler_chain_params sparams = llama_sampler_chain_default_params();
        smpl = llama_sampler_chain_init(sparams);
        if (temperature <= 0.01f) {
            llama_sampler_chain_add(smpl, llama_sampler_init_greedy());
        } else {
            llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40));
            llama_sampler_chain_add(smpl, llama_sampler_init_top_p(topP, 1));
            llama_sampler_chain_add(smpl, llama_sampler_init_temp(temperature));
            llama_sampler_chain_add(smpl, llama_sampler_init_dist((uint32_t) seed));
        }
    }

    std::string pending;
    while (ok && !aborted && generated < maxOut) {
        if (stopRequested()) break;

        llama_token id = llama_sampler_sample(smpl, ctx, -1);
        if (llama_vocab_is_eog(vocab, id)) break;

        char buf[256];
        int n = llama_token_to_piece(vocab, id, buf, (int32_t) sizeof(buf), 0, false);
        if (n < 0) {
            std::vector<char> big((size_t) (-n) + 8);
            n = llama_token_to_piece(vocab, id, big.data(), (int32_t) big.size(), 0, false);
            if (n > 0) pending.append(big.data(), (size_t) n);
        } else if (n > 0) {
            pending.append(buf, (size_t) n);
        }

        if (!pending.empty()) {
            const size_t cut = completeUtf8Prefix(pending);
            if (cut > 0) {
                emitPiece(env, callback, onToken, pending.substr(0, cut));
                pending.erase(0, cut);
            }
        }

        generated++;
        if (generated >= maxOut) break;
        if (stopRequested()) break;

        if (!decodeChunk(&id, 1, pos, true)) { ok = false; break; }
        pos++;
    }

    if (!pending.empty()) {
        emitPiece(env, callback, onToken, pending);
    }

    if (smpl != nullptr) llama_sampler_free(smpl);
    llama_batch_free(batch);
    llama_free(ctx);

    __android_log_print(ANDROID_LOG_INFO, TAG, "Génération terminée : %d jetons (ok=%d)", generated, ok ? 1 : 0);
    return ok ? generated : -4;
}
