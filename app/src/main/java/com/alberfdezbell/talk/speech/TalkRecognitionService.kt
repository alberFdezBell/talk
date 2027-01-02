package com.alberfdezbell.talk.speech

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.alberfdezbell.talk.asr.TalkAsrManager
import com.alberfdezbell.talk.asr.TinyAsrEventParser
import com.alberfdezbell.talk.asr.TinyAsrNative
import com.alberfdezbell.talk.audio.AudioRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class TalkRecognitionService : RecognitionService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioRecorder = AudioRecorder()
    private val sessionLock = Any()

    private var sessionHandle: Long = 0L
    private var committedText: String = ""
    private var partialText: String = ""
    private var activeCallback: Callback? = null

    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        if (listener == null) return

        val hasPerm = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPerm) {
            listener.error(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
            return
        }

        stopCurrentSession()
        activeCallback = listener
        committedText = ""
        partialText = ""

        serviceScope.launch {
            val loaded = TalkAsrManager.ensureLoaded(applicationContext)
            if (loaded.isFailure) {
                activeCallback?.error(SpeechRecognizer.ERROR_CLIENT)
                return@launch
            }

            val newSession = synchronized(sessionLock) {
                TalkAsrManager.newSession("es")
            }
            if (newSession == 0L) {
                activeCallback?.error(SpeechRecognizer.ERROR_CLIENT)
                return@launch
            }

            synchronized(sessionLock) {
                sessionHandle = newSession
            }

            activeCallback?.readyForSpeech(Bundle())
            activeCallback?.beginningOfSpeech()

            audioRecorder.start(
                scope = serviceScope,
                onChunk = { pcm, count ->
                    val json = synchronized(sessionLock) {
                        if (sessionHandle != 0L) {
                            TinyAsrNative.nativeSessionPush(sessionHandle, pcm, count)
                        } else {
                            "[]"
                        }
                    }
                    processDelta(json, emitPartial = true)
                },
                onError = {
                    stopCurrentSession()
                    activeCallback?.error(SpeechRecognizer.ERROR_AUDIO)
                }
            )
        }
    }

    override fun onStopListening(listener: Callback?) {
        audioRecorder.stop()
        val cb = listener ?: activeCallback

        serviceScope.launch {
            val finishJson = synchronized(sessionLock) {
                if (sessionHandle != 0L) {
                    val res = TinyAsrNative.nativeSessionFinish(sessionHandle)
                    TinyAsrNative.nativeSessionFree(sessionHandle)
                    sessionHandle = 0L
                    res
                } else {
                    "[]"
                }
            }
            processDelta(finishJson, emitPartial = false)
            val finalText = buildDisplayText()
            cb?.endOfSpeech()
            cb?.results(buildResultsBundle(finalText))
            activeCallback = null
        }
    }

    override fun onCancel(listener: Callback?) {
        stopCurrentSession()
        activeCallback = null
    }

    private fun stopCurrentSession() {
        audioRecorder.stop()
        synchronized(sessionLock) {
            if (sessionHandle != 0L) {
                TinyAsrNative.nativeSessionFree(sessionHandle)
                sessionHandle = 0L
            }
        }
    }

    private fun processDelta(json: String, emitPartial: Boolean) {
        val delta = TinyAsrEventParser.parse(json)
        if (delta.committedWords.isEmpty() && delta.partialWords == null) return

        committedText = TinyAsrEventParser.appendWords(committedText, delta.committedWords)
        partialText = if (delta.partialWords != null) {
            TinyAsrEventParser.appendWords("", delta.partialWords)
        } else if (delta.committedWords.isNotEmpty()) {
            ""
        } else {
            partialText
        }

        if (emitPartial) {
            val text = buildDisplayText()
            if (text.isNotEmpty()) {
                activeCallback?.partialResults(buildResultsBundle(text))
            }
        }
    }

    private fun buildDisplayText(): String {
        return if (partialText.isBlank()) {
            committedText
        } else if (committedText.isEmpty() || committedText.last().isWhitespace()) {
            committedText + partialText
        } else {
            "$committedText $partialText"
        }
    }

    private fun buildResultsBundle(text: String): Bundle {
        return Bundle().apply {
            putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
        }
    }

    override fun onDestroy() {
        stopCurrentSession()
        serviceScope.cancel()
        super.onDestroy()
    }
}
