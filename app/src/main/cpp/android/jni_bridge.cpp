// JNI surface for com.quillandcell.den128.core.NativeBridge.
// Thin by design: argument marshalling only; all logic is in EmuSession / LibretroCore.
#include <android/log.h>
#include <android/native_window_jni.h>
#include <jni.h>
#include <string>

#include "emu_session.h"

using den::EmuSession;

namespace {
std::string str(JNIEnv* env, jstring s) {
    if (!s) return {};
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string out(c);
    env->ReleaseStringUTFChars(s, c);
    return out;
}
EmuSession* S(jlong h) { return reinterpret_cast<EmuSession*>(h); }
}  // namespace

#define JNI(ret, name) extern "C" JNIEXPORT ret JNICALL Java_com_quillandcell_den128_core_NativeBridge_##name

JNI(void, nativeInitLogging)(JNIEnv*, jobject) {
    den::LibretroCore::setLogSink([](int level, const char* msg) {
#ifdef NDEBUG
        // Release: errors only. Core info/debug lines can include the user's file paths.
        if (level < RETRO_LOG_ERROR) return;
#endif
        int prio = level >= RETRO_LOG_ERROR ? ANDROID_LOG_ERROR
                 : level == RETRO_LOG_WARN  ? ANDROID_LOG_WARN
                 : level == RETRO_LOG_DEBUG ? ANDROID_LOG_DEBUG : ANDROID_LOG_INFO;
        __android_log_write(prio, "den-core", msg);
    });
}

// Returns a session handle, or 0 and fills errorOut[0].
JNI(jlong, nativeCreate)(JNIEnv* env, jobject, jstring coreLib, jstring systemDir, jstring saveDir,
                         jobjectArray errorOut) {
    auto* s = new EmuSession();
    std::string err;
    if (!s->openCore(str(env, coreLib), str(env, systemDir), str(env, saveDir), &err)) {
        delete s;
        env->SetObjectArrayElement(errorOut, 0, env->NewStringUTF(err.c_str()));
        return 0;
    }
    return reinterpret_cast<jlong>(s);
}

// {code, title, picture} of a disc, or null; busy[0] = true when a game is open.
JNI(jobjectArray, nativeDiscInfo)(JNIEnv* env, jobject, jstring coreLib, jstring path, jbooleanArray busy) {
    den::LibretroCore::DiscInfo d;
    const int r = den::LibretroCore::discInfo(str(env, coreLib), str(env, path), d);
    if (r == -2) { const jboolean yes = JNI_TRUE; env->SetBooleanArrayRegion(busy, 0, 1, &yes); }
    if (r != 0) return nullptr;
    jobjectArray out = env->NewObjectArray(3, env->FindClass("java/lang/Object"), nullptr);
    env->SetObjectArrayElement(out, 0, env->NewStringUTF(d.code.c_str()));
    env->SetObjectArrayElement(out, 1, env->NewStringUTF(d.title.c_str()));
    jbyteArray art = env->NewByteArray(jsize(d.art.size()));
    env->SetByteArrayRegion(art, 0, jsize(d.art.size()), reinterpret_cast<const jbyte*>(d.art.data()));
    env->SetObjectArrayElement(out, 2, art);
    return out;
}

JNI(void, nativeSetOption)(JNIEnv* env, jobject, jlong h, jstring k, jstring v) {
    S(h)->setOption(str(env, k), str(env, v));
}

// Returns null on success, or an error message. memoryCard: unused ("").
JNI(jstring, nativeLoadGame)(JNIEnv* env, jobject, jlong h, jstring path, jstring memoryCard) {
    std::string err;
    return S(h)->loadGame(str(env, path), str(env, memoryCard), &err) ? nullptr : env->NewStringUTF(err.c_str());
}
JNI(void, nativeSetAspectMode)(JNIEnv*, jobject, jlong h, jint mode) { S(h)->setAspectMode(mode); }

JNI(void, nativeStart)(JNIEnv*, jobject, jlong h) { S(h)->start(); }
JNI(void, nativeSetPaused)(JNIEnv*, jobject, jlong h, jboolean p) { S(h)->setPaused(p); }
JNI(void, nativeDestroy)(JNIEnv*, jobject, jlong h) { delete S(h); }

JNI(void, nativeSetSurface)(JNIEnv* env, jobject, jlong h, jobject surface) {
    ANativeWindow* w = surface ? ANativeWindow_fromSurface(env, surface) : nullptr;
    S(h)->setWindow(w);
    if (w) ANativeWindow_release(w);  // session took its own reference
}

JNI(void, nativeSetButtons)(JNIEnv*, jobject, jlong h, jint port, jint mask) {
    S(h)->setButtons(unsigned(port), uint16_t(mask));
}
JNI(void, nativeSetAnalog)(JNIEnv*, jobject, jlong h, jint port, jint stick, jint x, jint y) {
    S(h)->setAnalog(unsigned(port), unsigned(stick), int16_t(x), int16_t(y));
}
JNI(void, nativeSetTriggers)(JNIEnv*, jobject, jlong h, jint port, jint l, jint r) {
    S(h)->setTriggers(unsigned(port), int16_t(l), int16_t(r));
}
JNI(void, nativeSetGun)(JNIEnv*, jobject, jlong h, jint port, jfloat x, jfloat y, jboolean offscreen, jint buttons) {
    S(h)->setGun(unsigned(port), x, y, offscreen, uint32_t(buttons));
}
JNI(jstring, nativeCoreError)(JNIEnv* env, jobject, jlong h) {
    const std::string e = S(h)->coreError();
    return e.empty() ? nullptr : env->NewStringUTF(e.c_str());
}
JNI(jboolean, nativeGraphicsFailed)(JNIEnv*, jobject, jlong h) { return S(h)->graphicsFailed(); }
JNI(void, nativeSetFastForward)(JNIEnv*, jobject, jlong h, jboolean on) { S(h)->setFastForward(on); }
JNI(void, nativeSetFastForwardSpeed)(JNIEnv*, jobject, jlong h, jint speed) { S(h)->setFastForwardSpeed(speed); }
JNI(void, nativeSetSmoothing)(JNIEnv*, jobject, jlong h, jboolean on) { S(h)->setSmoothing(on); }

JNI(jboolean, nativeSaveState)(JNIEnv* env, jobject, jlong h, jstring path) { return S(h)->saveState(str(env, path)); }
JNI(jboolean, nativeLoadState)(JNIEnv* env, jobject, jlong h, jstring path) { return S(h)->loadState(str(env, path)); }
JNI(jint, nativeDiscCount)(JNIEnv*, jobject, jlong h) { return jint(S(h)->discCount()); }
JNI(jint, nativeCurrentDisc)(JNIEnv*, jobject, jlong h) { return jint(S(h)->currentDisc()); }
JNI(jboolean, nativeSwapDisc)(JNIEnv*, jobject, jlong h, jint i) { return S(h)->swapDisc(unsigned(i)); }
JNI(void, nativeReset)(JNIEnv*, jobject, jlong h) { S(h)->reset(); }
JNI(void, nativeSetControllerType)(JNIEnv*, jobject, jlong h, jint port, jint device) {
    S(h)->setControllerType(unsigned(port), unsigned(device));
}
JNI(jboolean, nativeSetCheats)(JNIEnv* env, jobject, jlong h, jobjectArray codes) {
    std::vector<std::string> v;
    jsize n = codes ? env->GetArrayLength(codes) : 0;
    for (jsize i = 0; i < n; ++i) {
        auto js = static_cast<jstring>(env->GetObjectArrayElement(codes, i));
        v.push_back(str(env, js));
        env->DeleteLocalRef(js);
    }
    return S(h)->setCheats(v) ? JNI_TRUE : JNI_FALSE;
}
JNI(jint, nativeGetRumble)(JNIEnv*, jobject, jlong h, jint port) { return jint(S(h)->rumble(unsigned(port))); }
JNI(void, nativeSetShader)(JNIEnv*, jobject, jlong h, jint mode) { S(h)->setShader(mode); }
JNI(void, nativeSetRewindEnabled)(JNIEnv*, jobject, jlong h, jboolean on, jint maxMb, jint interval) {
    S(h)->setRewindEnabled(on, size_t(maxMb) << 20, interval);
}
JNI(void, nativeSetRewinding)(JNIEnv*, jobject, jlong h, jboolean on) { S(h)->setRewinding(on); }
// [width, height, pixels...] as ARGB ints, or null if no frame yet
JNI(jintArray, nativeScreenshot)(JNIEnv* env, jobject, jlong h) {
    unsigned w = 0, hh = 0;
    auto px = S(h)->screenshot(&w, &hh);
    if (px.empty()) return nullptr;
    jintArray out = env->NewIntArray(jsize(px.size() + 2));
    if (!out) return nullptr;
    jint dims[2] = {jint(w), jint(hh)};
    env->SetIntArrayRegion(out, 0, 2, dims);
    env->SetIntArrayRegion(out, 2, jsize(px.size()), reinterpret_cast<const jint*>(px.data()));
    return out;
}
JNI(jstring, nativeCoreVersion)(JNIEnv* env, jobject, jlong h) {
    return env->NewStringUTF(S(h)->coreVersion().c_str());
}
JNI(jfloat, nativeMeasuredFps)(JNIEnv*, jobject, jlong h) { return S(h)->measuredFps(); }

