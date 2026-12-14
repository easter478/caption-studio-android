// Caption Studio — thin JNI bridge to whisper.cpp.
// transcribe() returns JSON: {"lang":"hi","words":[{"t0":120,"t1":480,"w":"वेल,"}, ...]} (times in ms).
#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <string>
#include <thread>
#include "whisper.h"

#define TAG "CaptionJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

namespace {
jbyteArray bytes(JNIEnv *env, const std::string &s) {
    jbyteArray a = env->NewByteArray((jsize) s.size());
    env->SetByteArrayRegion(a, 0, (jsize) s.size(), (const jbyte *) s.data());
    return a;
}

std::atomic<bool> g_abort{false};

struct ProgressCtx {
    JNIEnv *env;
    jobject cb;
    jmethodID mid;
};

void on_progress(whisper_context *, whisper_state *, int progress, void *user) {
    auto *p = static_cast<ProgressCtx *>(user);
    if (p && p->cb) p->env->CallVoidMethod(p->cb, p->mid, (jint) progress);
}

bool on_abort(void *) { return g_abort.load(); }

void json_escape(std::string &out, const char *s) {
    for (const unsigned char *c = (const unsigned char *) s; *c; ++c) {
        switch (*c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\n': out += "\\n"; break;
            case '\r': break;
            case '\t': out += ' '; break;
            default:
                if (*c < 0x20) break;
                out += (char) *c;
        }
    }
}
}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_captionstudio_app_engine_WhisperLib_initContext(JNIEnv *env, jobject, jstring path) {
    const char *p = env->GetStringUTFChars(path, nullptr);
    whisper_context_params cp = whisper_context_default_params();
    cp.use_gpu = false;
    cp.flash_attn = true;
    whisper_context *ctx = whisper_init_from_file_with_params(p, cp);
    env->ReleaseStringUTFChars(path, p);
    return (jlong) ctx;
}

extern "C" JNIEXPORT void JNICALL
Java_com_captionstudio_app_engine_WhisperLib_freeContext(JNIEnv *, jobject, jlong ctx) {
    if (ctx) whisper_free((whisper_context *) ctx);
}

extern "C" JNIEXPORT void JNICALL
Java_com_captionstudio_app_engine_WhisperLib_abort(JNIEnv *, jobject) {
    g_abort.store(true);
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_captionstudio_app_engine_WhisperLib_transcribe(JNIEnv *env, jobject, jlong ctxPtr, jfloatArray samples,
                                                         jstring lang, jint threads, jstring prompt, jobject cb) {
    auto *ctx = (whisper_context *) ctxPtr;
    if (!ctx) return bytes(env, "{\"error\":\"no model\"}");
    g_abort.store(false);

    const char *l = env->GetStringUTFChars(lang, nullptr);
    std::string language(l);
    env->ReleaseStringUTFChars(lang, l);
    const char *pr = prompt ? env->GetStringUTFChars(prompt, nullptr) : nullptr;
    std::string promptStr = pr ? pr : "";
    if (pr) env->ReleaseStringUTFChars(prompt, pr);

    whisper_full_params wp = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    wp.n_threads = threads > 0 ? threads : (int) std::max(1u, std::thread::hardware_concurrency() - 2);
    wp.print_realtime = false;
    wp.print_progress = false;
    wp.print_timestamps = false;
    wp.print_special = false;
    wp.translate = false;
    wp.language = language.c_str();     // "auto" detects
    wp.detect_language = false;
    wp.token_timestamps = true;
    wp.max_len = 1;                     // one word per segment
    wp.split_on_word = true;
    wp.suppress_nst = true;
    wp.no_context = false;
    wp.initial_prompt = promptStr.empty() ? nullptr : promptStr.c_str();

    ProgressCtx pc{env, cb, nullptr};
    if (cb) {
        jclass k = env->GetObjectClass(cb);
        pc.mid = env->GetMethodID(k, "onProgress", "(I)V");
        wp.progress_callback = on_progress;
        wp.progress_callback_user_data = &pc;
    }
    wp.abort_callback = on_abort;
    wp.abort_callback_user_data = nullptr;

    jsize n = env->GetArrayLength(samples);
    jfloat *data = env->GetFloatArrayElements(samples, nullptr);
    int rc = whisper_full(ctx, wp, data, n);
    env->ReleaseFloatArrayElements(samples, data, JNI_ABORT);

    if (g_abort.load()) return bytes(env, "{\"error\":\"cancelled\"}");
    if (rc != 0) return bytes(env, "{\"error\":\"transcription failed\"}");

    std::string out = "{\"lang\":\"";
    out += whisper_lang_str(whisper_full_lang_id(ctx));
    out += "\",\"words\":[";
    int segs = whisper_full_n_segments(ctx);
    bool first = true;
    for (int i = 0; i < segs; ++i) {
        const char *t = whisper_full_get_segment_text(ctx, i);
        if (!t || !*t) continue;
        if (!first) out += ',';
        first = false;
        out += "{\"t0\":" + std::to_string(whisper_full_get_segment_t0(ctx, i) * 10);
        out += ",\"t1\":" + std::to_string(whisper_full_get_segment_t1(ctx, i) * 10);
        out += ",\"w\":\"";
        json_escape(out, t);
        out += "\"}";
    }
    out += "]}";
    LOGI("transcribed %d segments", segs);
    return bytes(env, out);
}
