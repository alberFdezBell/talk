#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <android/log.h>
#include "tinyasr.h"

#define LOG_TAG "TalkJNI"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static char g_last_err[512] = {0};

static double monotonic_clock(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (double)ts.tv_sec + (double)ts.tv_nsec * 1e-9;
}

JNIEXPORT jstring JNICALL
Java_com_alberfdezbell_talk_asr_TinyAsrNative_nativeGetLastError(
        JNIEnv *env, jobject thiz) {
    return (*env)->NewStringUTF(env, g_last_err);
}

JNIEXPORT jlong JNICALL
Java_com_alberfdezbell_talk_asr_TinyAsrNative_nativeLoadModels(
        JNIEnv *env, jobject thiz, jstring asr_path, jstring vad_path) {
    const char *c_asr = (*env)->GetStringUTFChars(env, asr_path, NULL);
    const char *c_vad = (*env)->GetStringUTFChars(env, vad_path, NULL);
    g_last_err[0] = '\0';

    tinyasr_models *models = tinyasr_load_file(c_asr, c_vad, g_last_err, sizeof(g_last_err));

    (*env)->ReleaseStringUTFChars(env, asr_path, c_asr);
    (*env)->ReleaseStringUTFChars(env, vad_path, c_vad);

    if (models == NULL) {
        LOGE("tinyasr_load_file failed: %s", g_last_err);
        return 0L;
    }

    tinyasr_set_threads(models, 4);
    return (jlong)(intptr_t)models;
}

JNIEXPORT void JNICALL
Java_com_alberfdezbell_talk_asr_TinyAsrNative_nativeFreeModels(
        JNIEnv *env, jobject thiz, jlong models_handle) {
    if (models_handle != 0L) {
        tinyasr_models *models = (tinyasr_models *)(intptr_t)models_handle;
        tinyasr_free(models);
    }
}

JNIEXPORT jlong JNICALL
Java_com_alberfdezbell_talk_asr_TinyAsrNative_nativeSessionNew(
        JNIEnv *env, jobject thiz, jlong models_handle, jstring lang) {
    if (models_handle == 0L) return 0L;
    tinyasr_models *models = (tinyasr_models *)(intptr_t)models_handle;
    const char *c_lang = (*env)->GetStringUTFChars(env, lang, NULL);
    g_last_err[0] = '\0';

    tinyasr_session *session = tinyasr_session_new(
            models, c_lang, monotonic_clock, 0, 0, g_last_err, sizeof(g_last_err));

    (*env)->ReleaseStringUTFChars(env, lang, c_lang);

    if (session == NULL) {
        LOGE("tinyasr_session_new failed: %s", g_last_err);
        return 0L;
    }
    return (jlong)(intptr_t)session;
}

JNIEXPORT jstring JNICALL
Java_com_alberfdezbell_talk_asr_TinyAsrNative_nativeSessionPush(
        JNIEnv *env, jobject thiz, jlong session_handle, jfloatArray pcm, jint n) {
    if (session_handle == 0L || pcm == NULL || n <= 0) {
        return (*env)->NewStringUTF(env, "[]");
    }
    tinyasr_session *session = (tinyasr_session *)(intptr_t)session_handle;
    jfloat *buf = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (buf == NULL) {
        return (*env)->NewStringUTF(env, "[]");
    }

    const char *json = tinyasr_session_push(session, buf, (size_t)n);
    (*env)->ReleaseFloatArrayElements(env, pcm, buf, JNI_ABORT);

    return (*env)->NewStringUTF(env, json != NULL ? json : "[]");
}

JNIEXPORT jstring JNICALL
Java_com_alberfdezbell_talk_asr_TinyAsrNative_nativeSessionFinish(
        JNIEnv *env, jobject thiz, jlong session_handle) {
    if (session_handle == 0L) {
        return (*env)->NewStringUTF(env, "[]");
    }
    tinyasr_session *session = (tinyasr_session *)(intptr_t)session_handle;
    const char *json = tinyasr_session_finish(session);
    return (*env)->NewStringUTF(env, json != NULL ? json : "[]");
}

JNIEXPORT void JNICALL
Java_com_alberfdezbell_talk_asr_TinyAsrNative_nativeSessionFree(
        JNIEnv *env, jobject thiz, jlong session_handle) {
    if (session_handle != 0L) {
        tinyasr_session *session = (tinyasr_session *)(intptr_t)session_handle;
        tinyasr_session_free(session);
    }
}
