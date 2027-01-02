package com.alberfdezbell.talk.ime

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.alberfdezbell.talk.MainActivity
import com.alberfdezbell.talk.asr.TalkAsrManager
import com.alberfdezbell.talk.asr.TinyAsrEventParser
import com.alberfdezbell.talk.asr.TinyAsrNative
import com.alberfdezbell.talk.audio.AudioRecorder
import helium314.keyboard.latin.LatinIME
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object TalkKeyboardVoiceController {
    private val voiceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioRecorder = AudioRecorder()
    private val sessionLock = Any()

    private var sessionHandle: Long = 0L

    @Volatile
    var isListening: Boolean = false
        private set

    @JvmStatic
    fun toggleListening(ime: LatinIME) {
        if (isListening) {
            stopListening(ime)
        } else {
            startListening(ime)
        }
    }

    @JvmStatic
    fun stopListening(ime: LatinIME?) {
        if (!isListening && sessionHandle == 0L) return
        isListening = false
        audioRecorder.stop()

        voiceScope.launch {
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
            applyDelta(ime, finishJson)
            mainHandler.post {
                ime?.currentInputConnection?.finishComposingText()
            }
        }
    }

    private fun startListening(ime: LatinIME) {
        val hasPerm = ContextCompat.checkSelfPermission(
            ime,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPerm) {
            Toast.makeText(
                ime,
                "Abre Talk una vez para conceder permiso de micrófono",
                Toast.LENGTH_SHORT
            ).show()
            val intent = Intent(ime, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ime.startActivity(intent)
            return
        }

        isListening = true
        Toast.makeText(ime, "Escuchando…", Toast.LENGTH_SHORT).show()

        voiceScope.launch {
            val loaded = TalkAsrManager.ensureLoaded(ime.applicationContext)
            if (loaded.isFailure) {
                isListening = false
                mainHandler.post {
                    Toast.makeText(ime, "Error al cargar el modelo de voz", Toast.LENGTH_SHORT).show()
                }
                return@launch
            }

            val newSession = synchronized(sessionLock) {
                if (sessionHandle != 0L) {
                    TinyAsrNative.nativeSessionFree(sessionHandle)
                    sessionHandle = 0L
                }
                TalkAsrManager.newSession("es")
            }

            if (newSession == 0L) {
                isListening = false
                mainHandler.post {
                    Toast.makeText(ime, "No se pudo iniciar la sesión de voz", Toast.LENGTH_SHORT).show()
                }
                return@launch
            }

            synchronized(sessionLock) {
                sessionHandle = newSession
            }

            mainHandler.post {
                val ic = ime.currentInputConnection
                val before = ic?.getTextBeforeCursor(1, 0)
                if (!before.isNullOrEmpty() && !before.last().isWhitespace()) {
                    ic.commitText(" ", 1)
                }
            }

            audioRecorder.start(
                scope = voiceScope,
                onChunk = { pcm, count ->
                    val json = synchronized(sessionLock) {
                        if (sessionHandle != 0L) {
                            TinyAsrNative.nativeSessionPush(sessionHandle, pcm, count)
                        } else {
                            "[]"
                        }
                    }
                    applyDelta(ime, json)
                },
                onError = {
                    mainHandler.post {
                        stopListening(ime)
                    }
                }
            )
        }
    }

    private fun applyDelta(ime: LatinIME?, json: String) {
        val delta = TinyAsrEventParser.parse(json)
        if (delta.committedWords.isEmpty() && delta.partialWords == null) return

        mainHandler.post {
            val ic = ime?.currentInputConnection ?: return@post
            if (delta.committedWords.isNotEmpty()) {
                val before = ic.getTextBeforeCursor(1, 0)?.toString() ?: ""
                val appended = TinyAsrEventParser.appendWords(before, delta.committedWords)
                val toCommit = appended.removePrefix(before)
                if (toCommit.isNotEmpty()) {
                    ic.commitText(toCommit, 1)
                }
            }
            if (delta.partialWords != null) {
                val partialStr = TinyAsrEventParser.appendWords("", delta.partialWords)
                if (partialStr.isNotEmpty()) {
                    val before = ic.getTextBeforeCursor(1, 0)
                    val prefix = if (!before.isNullOrEmpty() && !before.last().isWhitespace()) " " else ""
                    ic.setComposingText(prefix + partialStr, 1)
                } else {
                    ic.setComposingText("", 1)
                }
            } else if (delta.committedWords.isNotEmpty()) {
                ic.setComposingText("", 1)
            }
        }
    }
}
