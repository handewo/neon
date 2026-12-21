package com.github.handewo.neon

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStreamWriter

/**
 * Backup files, where the user picks them with the system's file picker: that needs no permission.
 * [BackupFile] decides what a file holds; this reads and writes it, and brings its fonts into the
 * app.
 */
class BackupStore(private val context: Context, private val fonts: FontStore) {

    /**
     * Reads the backup at [uri]. Throws [NotABackup] when it is none, and an [IOException] when
     * there is nothing to read.
     */
    suspend fun read(uri: Uri): Backup = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")
        input.use { BackupFile.read(it) }
    }

    /** Writes [backup] to the document at [uri], which the picker has just made. */
    suspend fun write(uri: Uri, backup: Backup) = withContext(Dispatchers.IO) {
        // "wt" writes over what the document holds. Where a provider cannot, the plain mode does
        // as well on a document that was just made.
        val stream = try {
            context.contentResolver.openOutputStream(uri, "wt")
        } catch (e: Exception) {
            null
        }
        (stream ?: context.contentResolver.openOutputStream(uri) ?: throw IOException("Cannot open $uri")).use { out ->
            OutputStreamWriter(out, Charsets.UTF_8).use { BackupFile.write(backup, it) }
        }
    }

    /**
     * The fonts that [settings] and [history] are drawn in, those that are stored still. A font
     * is read when the file is written, not now: it can be many megabytes.
     */
    suspend fun fontsOf(settings: EditorStatus?, history: List<HistoryEntry>?): List<BackupFont> =
        withContext(Dispatchers.IO) {
            (listOfNotNull(settings?.font) + history.orEmpty().mapNotNull { it.font }).distinct().mapNotNull { id ->
                fonts.storedFile(id)?.let { file -> BackupFont(id, fonts.name(id) ?: "font", file.length()) { file.inputStream() } }
            }
        }

    /** Stores the font files of a backup, as picking each of them would, and tells how many are stored now. */
    suspend fun store(backupFonts: List<BackupFont>): Int =
        backupFonts.count { font -> font.bytes().let { bytes -> fonts.restore(bytes, font.name) } is FontImport.Stored }
}
