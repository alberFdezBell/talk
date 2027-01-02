package com.alberfdezbell.talk.ime

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.edit
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.prefs
import java.io.File
import java.util.zip.ZipInputStream

object HeliBoardMigration {
    private const val PREF_MIGRATION_HANDLED = "talk_heliboard_migration_handled"

    private val HELIBOARD_PACKAGES = listOf(
        "helium314.keyboard",
        "helium314.keyboard.debug",
        "org.dslul.openboard.inputmethod.latin"
    )

    fun findInstalledHeliBoardPackage(context: Context): String? {
        val pm = context.packageManager
        for (pkg in HELIBOARD_PACKAGES) {
            val installed = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
            }.isSuccess
            if (installed) return pkg
        }
        return null
    }

    fun shouldPromptMigration(context: Context): Boolean {
        if (findInstalledHeliBoardPackage(context) == null) return false
        return !context.prefs().getBoolean(PREF_MIGRATION_HANDLED, false)
    }

    fun markMigrationHandled(context: Context) {
        context.prefs().edit {
            putBoolean(PREF_MIGRATION_HANDLED, true)
        }
    }

    fun openHeliBoardApp(context: Context): Boolean {
        val pkg = findInstalledHeliBoardPackage(context) ?: return false
        val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(launchIntent) }.isSuccess
    }

    fun applyRecommendedSettings(context: Context) {
        context.prefs().edit {
            putBoolean(Settings.PREF_SHOW_NUMBER_ROW, true)
            putBoolean(Settings.PREF_AUTO_CORRECTION, false)
            putBoolean(Settings.PREF_SHOW_EMOJI_KEY, true)
            putBoolean(PREF_MIGRATION_HANDLED, true)
        }
    }

    fun importBackupZip(context: Context, uri: Uri): Result<Int> {
        return runCatching {
            var restoredFiles = 0
            val filesDir = context.filesDir
            val protectedDir = DeviceProtectedUtils.getFilesDir(context)

            context.contentResolver.openInputStream(uri)?.use { input ->
                ZipInputStream(input).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        val name = entry.name
                        if (!entry.isDirectory && !name.contains("..")) {
                            val targetBase = if (name.startsWith("unprotected/")) {
                                filesDir
                            } else {
                                protectedDir
                            }
                            val relPath = name.removePrefix("unprotected/")
                            val outFile = File(targetBase, relPath)
                            outFile.parentFile?.mkdirs()
                            outFile.outputStream().use { out ->
                                zip.copyTo(out)
                            }
                            restoredFiles++
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            } ?: error("No se pudo abrir el archivo de respaldo.")

            markMigrationHandled(context)
            restoredFiles
        }
    }
}
