package com.alberfdezbell.talk.asr

object TinyAsrNative {
    init {
        System.loadLibrary("talk_jni")
    }

    external fun nativeGetLastError(): String
    external fun nativeLoadModels(asrPath: String, vadPath: String): Long
    external fun nativeFreeModels(modelsHandle: Long)
    external fun nativeSessionNew(modelsHandle: Long, lang: String): Long
    external fun nativeSessionPush(sessionHandle: Long, pcm: FloatArray, n: Int): String
    external fun nativeSessionFinish(sessionHandle: Long): String
    external fun nativeSessionFree(sessionHandle: Long)
}
