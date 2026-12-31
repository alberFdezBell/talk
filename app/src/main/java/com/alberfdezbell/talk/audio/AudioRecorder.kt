package com.alberfdezbell.talk.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AudioRecorder {
    private var audioRecord: AudioRecord? = null
    private var recordingJob: Job? = null

    @SuppressLint("MissingPermission")
    fun start(
        scope: CoroutineScope,
        onChunk: (FloatArray, Int) -> Unit,
        onError: (String) -> Unit
    ) {
        stop()

        val sampleRate = 16000
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val audioFormat = AudioFormat.ENCODING_PCM_16BIT
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)
        if (minBuf <= 0) {
            onError("No se pudo inicializar el micrófono.")
            return
        }

        val bufferSize = maxOf(minBuf * 2, sampleRate / 2)
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            sampleRate,
            channelConfig,
            audioFormat,
            bufferSize
        )

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            onError("No se pudo abrir el micrófono.")
            return
        }

        audioRecord = recorder
        recorder.startRecording()

        recordingJob = scope.launch(Dispatchers.IO) {
            val chunkSize = 1600 // 100 ms at 16 kHz
            val shortBuf = ShortArray(chunkSize)
            val floatBuf = FloatArray(chunkSize)

            while (isActive) {
                val read = recorder.read(shortBuf, 0, chunkSize)
                if (read > 0) {
                    for (i in 0 until read) {
                        floatBuf[i] = shortBuf[i] / 32768.0f
                    }
                    onChunk(floatBuf, read)
                } else if (read < 0) {
                    break
                }
            }
        }
    }

    fun stop() {
        recordingJob?.cancel()
        recordingJob = null
        audioRecord?.let { rec ->
            try {
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
            } catch (_: IllegalStateException) {
            } finally {
                rec.release()
            }
        }
        audioRecord = null
    }
}
