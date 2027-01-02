package com.alberfdezbell.talk.ime

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.alberfdezbell.talk.MainActivity
import com.alberfdezbell.talk.R
import com.alberfdezbell.talk.asr.TalkAsrManager
import com.alberfdezbell.talk.asr.TinyAsrEventParser
import com.alberfdezbell.talk.asr.TinyAsrNative
import com.alberfdezbell.talk.audio.AudioRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class TalkImeService : InputMethodService() {

    private val imeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioRecorder = AudioRecorder()
    private val sessionLock = Any()

    private var sessionHandle: Long = 0L

    @Volatile
    private var isListening = false

    private var statusTextView: TextView? = null
    private var micButton: ImageButton? = null

    override fun onCreateInputView(): View {
        val density = resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0A0A0C"))
            setPadding(dp(16), dp(14), dp(16), dp(16))
        }

        val status = TextView(this).apply {
            text = "Pulsa el micrófono para dictar"
            setTextColor(Color.parseColor("#A1A1AA"))
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(12))
        }
        statusTextView = status
        root.addView(status)

        val micBtn = ImageButton(this).apply {
            setImageResource(R.drawable.ic_tile_mic)
            setColorFilter(Color.parseColor("#0A0A0C"))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(Color.WHITE)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(60)
            )
            setOnClickListener {
                if (isListening) {
                    stopListening()
                } else {
                    startListening()
                }
            }
        }
        micButton = micBtn
        root.addView(micBtn)

        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
            }
        }

        val switchBtn = Button(this).apply {
            text = "Volver al teclado"
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 14f
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#27272A"))
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                marginEnd = dp(8)
            }
            setOnClickListener {
                stopListening()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    switchToPreviousInputMethod()
                } else {
                    @Suppress("DEPRECATION")
                    val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                    @Suppress("DEPRECATION")
                    imm.switchToLastInputMethod(window?.window?.attributes?.token)
                }
            }
        }

        val enterBtn = Button(this).apply {
            text = "Enviar / Intro"
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 14f
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#27272A"))
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f)
            setOnClickListener {
                stopListening()
                sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            }
        }

        bottomRow.addView(switchBtn)
        bottomRow.addView(enterBtn)
        root.addView(bottomRow)

        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        updateUi(listening = false, status = "Pulsa el micrófono para dictar")
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        stopListening()
        super.onFinishInputView(finishingInput)
    }

    override fun onWindowHidden() {
        stopListening()
        super.onWindowHidden()
    }

    private fun startListening() {
        if (isListening) return

        val hasPerm = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPerm) {
            updateUi(listening = false, status = "Abre Talk primero para dar permiso de micrófono")
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
            return
        }

        updateUi(listening = true, status = "Cargando modelo…")

        imeScope.launch {
            val loaded = TalkAsrManager.ensureLoaded(applicationContext)
            if (loaded.isFailure) {
                mainHandler.post {
                    updateUi(listening = false, status = "Error al cargar el modelo")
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
                mainHandler.post {
                    updateUi(listening = false, status = "No se pudo iniciar la sesión")
                }
                return@launch
            }

            synchronized(sessionLock) {
                sessionHandle = newSession
            }

            // Ensure leading space if text before cursor doesn't end with whitespace
            mainHandler.post {
                val ic = currentInputConnection
                val before = ic?.getTextBeforeCursor(1, 0)
                if (!before.isNullOrEmpty() && !before.last().isWhitespace()) {
                    ic.commitText(" ", 1)
                }
                updateUi(listening = true, status = "Escuchando… (pulsa para parar)")
            }

            audioRecorder.start(
                scope = imeScope,
                onChunk = { pcm, count ->
                    val json = synchronized(sessionLock) {
                        if (sessionHandle != 0L) {
                            TinyAsrNative.nativeSessionPush(sessionHandle, pcm, count)
                        } else {
                            "[]"
                        }
                    }
                    applyDeltaToInputConnection(json)
                },
                onError = {
                    mainHandler.post {
                        stopListening()
                    }
                }
            )
        }
    }

    private fun stopListening() {
        if (!isListening && sessionHandle == 0L) return
        audioRecorder.stop()
        updateUi(listening = false, status = "Pulsa el micrófono para dictar")

        imeScope.launch {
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
            applyDeltaToInputConnection(finishJson)
            mainHandler.post {
                currentInputConnection?.finishComposingText()
            }
        }
    }

    private fun applyDeltaToInputConnection(json: String) {
        val delta = TinyAsrEventParser.parse(json)
        if (delta.committedWords.isEmpty() && delta.partialWords == null) return

        mainHandler.post {
            val ic = currentInputConnection ?: return@post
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

    private fun updateUi(listening: Boolean, status: String) {
        isListening = listening
        mainHandler.post {
            statusTextView?.text = status
            val density = resources.displayMetrics.density
            micButton?.apply {
                setColorFilter(if (listening) Color.WHITE else Color.parseColor("#0A0A0C"))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 16f * density
                    setColor(if (listening) Color.parseColor("#DC2626") else Color.WHITE)
                }
            }
        }
    }

    override fun onDestroy() {
        stopListening()
        imeScope.cancel()
        super.onDestroy()
    }
}
