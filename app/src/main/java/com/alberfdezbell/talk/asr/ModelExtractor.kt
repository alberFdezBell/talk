package com.alberfdezbell.talk.asr

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.util.zip.GZIPInputStream

data class ModelPaths(
    val asrPath: String,
    val vadPath: String
)

object ModelExtractor {
    private const val ASR_ASSET = "en-es-it-pt.tzf.dat"
    private const val ASR_FILE = "en-es-it-pt.tzf"
    private const val VAD_ASSET = "silero_vad.onnx.dat"
    private const val VAD_FILE = "silero_vad.onnx"

    fun ensureModelsExtracted(context: Context): ModelPaths {
        val modelsDir = File(context.filesDir, "models").apply { mkdirs() }
        val asrOut = File(modelsDir, ASR_FILE)
        val vadOut = File(modelsDir, VAD_FILE)

        if (!asrOut.exists() || asrOut.length() == 0L) {
            extractGzipAsset(context, ASR_ASSET, asrOut)
        }
        if (!vadOut.exists() || vadOut.length() == 0L) {
            extractGzipAsset(context, VAD_ASSET, vadOut)
        }

        return ModelPaths(
            asrPath = asrOut.absolutePath,
            vadPath = vadOut.absolutePath
        )
    }

    private fun extractGzipAsset(context: Context, assetName: String, outFile: File) {
        val tmpFile = File(outFile.parentFile, "${outFile.name}.tmp")
        context.assets.open(assetName).use { raw ->
            GZIPInputStream(raw, 65536).use { gz ->
                FileOutputStream(tmpFile).use { out ->
                    gz.copyTo(out, bufferSize = 65536)
                }
            }
        }
        if (outFile.exists()) outFile.delete()
        tmpFile.renameTo(outFile)
    }
}
