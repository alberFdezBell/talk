package com.alberfdezbell.talk.asr

import android.content.Context

object TalkAsrManager {
    private val loadLock = Any()

    @Volatile
    private var modelsHandle: Long = 0L

    fun isReady(): Boolean = modelsHandle != 0L

    fun ensureLoaded(context: Context): Result<Long> {
        val current = modelsHandle
        if (current != 0L) return Result.success(current)

        synchronized(loadLock) {
            val recheck = modelsHandle
            if (recheck != 0L) return Result.success(recheck)

            return try {
                val paths = ModelExtractor.ensureModelsExtracted(context.applicationContext)
                val handle = TinyAsrNative.nativeLoadModels(paths.asrPath, paths.vadPath)
                if (handle == 0L) {
                    val err = TinyAsrNative.nativeGetLastError()
                        .ifBlank { "tinyasr_load_file devolvió NULL" }
                    Result.failure(IllegalStateException(err))
                } else {
                    modelsHandle = handle
                    Result.success(handle)
                }
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }
    }

    fun newSession(lang: String = "es"): Long {
        val handle = modelsHandle
        if (handle == 0L) return 0L
        return TinyAsrNative.nativeSessionNew(handle, lang)
    }
}
