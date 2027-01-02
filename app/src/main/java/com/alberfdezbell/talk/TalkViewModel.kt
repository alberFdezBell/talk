package com.alberfdezbell.talk

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alberfdezbell.talk.asr.TalkAsrManager
import com.alberfdezbell.talk.asr.TinyAsrEventParser
import com.alberfdezbell.talk.asr.TinyAsrNative
import com.alberfdezbell.talk.audio.AudioRecorder
import com.alberfdezbell.talk.ime.HeliBoardMigration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TalkUiState(
    val text: String = "",
    val partialText: String = "",
    val isListening: Boolean = false,
    val isModelReady: Boolean = false,
    val isModelLoading: Boolean = true,
    val modelError: String? = null,
    val showClearConfirm: Boolean = false,
    val showHelpTutorial: Boolean = false,
    val showMigrationScreen: Boolean = false,
    val isHeliBoardInstalled: Boolean = false,
    val errorMessage: String? = null
) {
    val displayText: String
        get() = if (partialText.isBlank()) {
            text
        } else if (text.isEmpty() || text.last().isWhitespace()) {
            text + partialText
        } else {
            "$text $partialText"
        }
}

class TalkViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(TalkUiState())
    val uiState: StateFlow<TalkUiState> = _uiState.asStateFlow()

    private val audioRecorder = AudioRecorder()
    private val sessionLock = Any()

    private var sessionHandle: Long = 0L

    init {
        checkHeliBoard()
        loadModels()
    }

    private fun checkHeliBoard() {
        val installed = HeliBoardMigration.findInstalledHeliBoardPackage(getApplication()) != null
        val shouldPrompt = HeliBoardMigration.shouldPromptMigration(getApplication())
        _uiState.update {
            it.copy(
                isHeliBoardInstalled = installed,
                showMigrationScreen = shouldPrompt
            )
        }
    }

    fun openMigrationScreen() {
        _uiState.update { it.copy(showMigrationScreen = true) }
    }

    fun dismissMigrationScreen(markHandled: Boolean = true) {
        if (markHandled) {
            HeliBoardMigration.markMigrationHandled(getApplication())
        }
        _uiState.update { it.copy(showMigrationScreen = false) }
    }

    fun retryLoadModels() {
        if (_uiState.value.isModelLoading || _uiState.value.isModelReady) return
        _uiState.update { it.copy(isModelLoading = true, modelError = null, errorMessage = null) }
        loadModels()
    }

    private fun loadModels() {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                TalkAsrManager.ensureLoaded(getApplication())
            }
            val err = result.exceptionOrNull()?.let {
                it.message ?: "${it.javaClass.simpleName}"
            }
            _uiState.update {
                it.copy(
                    isModelReady = result.isSuccess,
                    isModelLoading = false,
                    modelError = err,
                    errorMessage = err
                )
            }
        }
    }

    fun onTextEdited(newText: String) {
        if (_uiState.value.isListening) {
            pauseListening()
        }
        _uiState.update { it.copy(text = newText, partialText = "") }
    }

    fun onTextFieldFocused() {
        if (_uiState.value.isListening) {
            pauseListening()
        }
    }

    fun toggleListening() {
        if (_uiState.value.isListening) {
            pauseListening()
        } else {
            startListening()
        }
    }

    private fun startListening() {
        if (!_uiState.value.isModelReady || _uiState.value.isListening) return

        val newSession = synchronized(sessionLock) {
            if (sessionHandle != 0L) {
                TinyAsrNative.nativeSessionFree(sessionHandle)
                sessionHandle = 0L
            }
            TalkAsrManager.newSession("es")
        }

        if (newSession == 0L) {
            val err = runCatching { TinyAsrNative.nativeGetLastError() }.getOrDefault("")
            _uiState.update {
                it.copy(errorMessage = "No se pudo iniciar la sesión de voz${if (err.isNotBlank()) ": $err" else "."}")
            }
            return
        }

        synchronized(sessionLock) {
            sessionHandle = newSession
        }

        _uiState.update { current ->
            val withSpace = if (current.text.isNotEmpty() && !current.text.last().isWhitespace()) {
                current.text + " "
            } else {
                current.text
            }
            current.copy(
                text = withSpace,
                partialText = "",
                isListening = true,
                errorMessage = null
            )
        }

        audioRecorder.start(
            scope = viewModelScope,
            onChunk = { pcm, count ->
                val json = synchronized(sessionLock) {
                    if (sessionHandle != 0L) {
                        TinyAsrNative.nativeSessionPush(sessionHandle, pcm, count)
                    } else {
                        "[]"
                    }
                }
                applyAsrJson(json)
            },
            onError = { msg ->
                _uiState.update { it.copy(isListening = false, errorMessage = msg) }
            }
        )
    }

    fun pauseListening() {
        if (!_uiState.value.isListening) return
        audioRecorder.stop()

        viewModelScope.launch(Dispatchers.IO) {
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
            applyAsrJson(finishJson)
            _uiState.update { current ->
                val merged = current.displayText
                current.copy(
                    text = merged,
                    partialText = "",
                    isListening = false
                )
            }
        }
    }

    private fun applyAsrJson(json: String) {
        val delta = TinyAsrEventParser.parse(json)
        if (delta.committedWords.isEmpty() && delta.partialWords == null) return

        _uiState.update { current ->
            val updatedCommitted = TinyAsrEventParser.appendWords(current.text, delta.committedWords)
            val updatedPartial = if (delta.partialWords != null) {
                TinyAsrEventParser.appendWords("", delta.partialWords)
            } else if (delta.committedWords.isNotEmpty()) {
                ""
            } else {
                current.partialText
            }
            current.copy(text = updatedCommitted, partialText = updatedPartial)
        }
    }

    fun requestClearConfirmation() {
        _uiState.update { it.copy(showClearConfirm = true) }
    }

    fun dismissClearConfirmation() {
        _uiState.update { it.copy(showClearConfirm = false) }
    }

    fun confirmClearText() {
        if (_uiState.value.isListening) {
            pauseListening()
        }
        _uiState.update {
            it.copy(
                text = "",
                partialText = "",
                showClearConfirm = false
            )
        }
    }

    fun openHelpTutorial() {
        _uiState.update { it.copy(showHelpTutorial = true) }
    }

    fun dismissHelpTutorial() {
        _uiState.update { it.copy(showHelpTutorial = false) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        audioRecorder.stop()
        synchronized(sessionLock) {
            if (sessionHandle != 0L) {
                TinyAsrNative.nativeSessionFree(sessionHandle)
                sessionHandle = 0L
            }
        }
    }
}
