package com.github.handewo.neon

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** What came of a font file the user picked. */
sealed class FontImport {
    /** The font is stored now, and [id] names it from here on. */
    class Stored(val id: String) : FontImport()

    /** The file does not hold a TrueType or OpenType font, the only kinds Android draws with. */
    object NotAFont : FontImport()

    /** The file could not be read. */
    object Unreadable : FontImport()
}

/**
 * The font files the user picks, copied into the app's own storage. A copy is there whatever
 * happens to the original, and picking a permission for the file is not needed.
 *
 * A font is named by its id, the SHA-256 of what it contains, which the saved settings, the
 * history and the display's Intent keep. So two copies of one font are one file, whoever picks
 * it and whatever the file was called. The id comes first in the stored file's name, and the
 * name the file was picked under follows it.
 */
class FontStore(private val context: Context) {

    private val directory: File
        get() = File(context.filesDir, FontFiles.DIRECTORY)

    /** Copies the font at [uri] into the storage. It reads the whole file, so it is not quick. */
    suspend fun import(uri: Uri): FontImport = withContext(Dispatchers.IO) {
        val dir = directory.apply { mkdirs() }
        // Copied into a file of its own first, so that a copy cut short leaves no half font.
        val partial = File(dir, ".${System.nanoTime()}$PARTIAL")
        val id: String
        try {
            id = copy(uri, partial)
        } catch (e: NotAFont) {
            partial.delete()
            return@withContext FontImport.NotAFont
        } catch (e: Exception) {
            partial.delete()
            return@withContext FontImport.Unreadable
        }
        store(partial, id, displayName(uri))
    }

    /** The file the font [id] is kept in, or null when it is gone. */
    fun storedFile(id: String): File? = file(directory, id)

    /**
     * Stores a font that came out of a backup file, as picking its file would ([import]). The
     * whole font is in memory, so one of many megabytes takes a moment.
     */
    suspend fun restore(content: ByteArray, name: String): FontImport = withContext(Dispatchers.IO) {
        if (!FontFiles.isFont(content)) return@withContext FontImport.NotAFont
        val dir = directory.apply { mkdirs() }
        val id = FontFiles.idOf(content)
        file(dir, id)?.let { return@withContext FontImport.Stored(id) }
        val partial = File(dir, ".${System.nanoTime()}$PARTIAL")
        try {
            partial.writeBytes(content)
        } catch (e: IOException) {
            partial.delete()
            return@withContext FontImport.Unreadable
        }
        store(partial, id, name)
    }

    /**
     * Keeps the copied font in [partial] under the [name] it goes by, and returns what names it
     * from here on. The same font stored before is enough. Android has to be able to draw with it.
     */
    private fun store(partial: File, id: String, name: String): FontImport {
        val dir = partial.parentFile
        val alreadyStored = file(dir, id)
        if (alreadyStored != null) {
            // The same font was picked before. One file is enough.
            partial.delete()
            return FontImport.Stored(id)
        }
        val file = File(dir, FontFiles.fileName(id, name))
        if (!partial.renameTo(file)) {
            partial.delete()
            return FontImport.Unreadable
        }
        val typeface = typefaceOf(file)
        if (typeface == null) {
            // It starts like a font, but Android cannot draw with it.
            file.delete()
            return FontImport.NotAFont
        }
        remember(id, file, typeface)
        return FontImport.Stored(id)
    }

    /** The name the font [id] was picked under, or null when its file is gone. */
    fun name(id: String): String? = file(directory, id)?.let { FontFiles.nameOf(it.name) }

    /**
     * The typeface of the font [id], or null: when [id] is null, which means the phone's own
     * font, or when the font's file is gone.
     */
    fun typeface(id: String?): Typeface? {
        if (id == null) return null
        cached(id)?.let { return it }
        val file = file(directory, id) ?: return null
        return typefaceOf(file)?.also { remember(id, file, it) }
    }

    /**
     * Deletes every stored font whose id is not in [keep], except one picked within the last
     * minute: whatever will use it is told of it only once the import has returned, and a
     * change made in that moment must not take the font from under it.
     */
    fun prune(keep: Set<String>) {
        val now = System.currentTimeMillis()
        directory.listFiles()?.forEach { file ->
            val id = FontFiles.idOf(file.name)
            if (id != null) {
                if (id !in keep && now - file.lastModified() > A_MINUTE) file.delete()
            } else if (now - file.lastModified() > AN_HOUR) {
                // What an import that was cut short left behind.
                file.delete()
            }
        }
    }

    /** Copies [uri] into [into], and returns what the content is named by: the hash of it. */
    private fun copy(uri: Uri, into: File): String {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")
        val digest = MessageDigest.getInstance("SHA-256")
        input.use { stream ->
            into.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                var first = 0 // The first four bytes, as one big-endian number
                var seen = 0
                while (true) {
                    val read = stream.read(buffer)
                    if (read == -1) break
                    for (i in 0 until minOf(read, 4 - seen)) {
                        first = (first shl 8) or (buffer[i].toInt() and 0xFF)
                        seen++
                    }
                    digest.update(buffer, 0, read)
                    out.write(buffer, 0, read)
                }
                if (!FontFiles.isFont(first)) throw NotAFont()
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    /** What the file was called where the user picked it. */
    private fun displayName(uri: Uri): String {
        val shown = try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (e: Exception) {
            null
        }
        return shown?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "font"
    }

    private class NotAFont : IOException()

    companion object {

        private const val PARTIAL = ".part"

        /** Typefaces built so far, the least recently used first. Building one reads a file. */
        private const val KEPT_TYPEFACES = 8

        private val typefaces = LinkedHashMap<String, Typeface>(16, 0.75f, true)

        /** The file each built typeface was built from, to tell when one is gone. */
        private val sources = HashMap<String, File>()

        /** The stored file of the font [id], or null. */
        private fun file(dir: File, id: String): File? =
            dir.listFiles()?.firstOrNull { FontFiles.idOf(it.name) == id }

        /**
         * The typeface Android builds from the file, or null when it cannot. A file that holds
         * several fonts gives the first of them.
         */
        private fun typefaceOf(file: File): Typeface? = try {
            Typeface.Builder(file).setTtcIndex(0).build()
        } catch (e: Exception) {
            null
        }

        /** The typeface built for the font [id] before, or null when there is none or its file is gone. */
        @Synchronized
        private fun cached(id: String): Typeface? =
            typefaces[id]?.takeIf { sources[id]?.exists() == true }

        @Synchronized
        private fun remember(id: String, source: File, typeface: Typeface) {
            typefaces.remove(id)
            typefaces[id] = typeface
            sources[id] = source
            while (typefaces.size > KEPT_TYPEFACES) {
                val leastRecentlyUsed = typefaces.keys.first()
                typefaces.remove(leastRecentlyUsed)
                sources.remove(leastRecentlyUsed)
            }
        }
    }
}

/** How long a font picked lately is kept whatever uses it. */
private const val A_MINUTE = 60L * 1000

/** The time after which what a cut-short import left is deleted. */
private const val AN_HOUR = 60L * 60 * 1000

/** How stored font files are told apart and named. Pure, so that it can be unit-tested. */
object FontFiles {
    /** The folder in the app's own files that keeps them. */
    const val DIRECTORY = "fonts"

    /** The length of a font's id: the SHA-256 of its content, in hex. */
    const val ID_LENGTH = 64

    /** The most characters of the name a font was picked under that a file's name keeps. */
    const val NAME_LENGTH = 80

    /**
     * Whether the first four bytes of a file, read as one big-endian number, are those of a
     * TrueType or OpenType font, or of a collection of them. Android draws with these and
     * no others: a WOFF file, for one, is not among them.
     */
    fun isFont(firstFourBytes: Int): Boolean =
        firstFourBytes == 0x00010000 || // TrueType
            firstFourBytes == 0x4F54544F || // "OTTO": OpenType
            firstFourBytes == 0x74727565 || // "true"
            firstFourBytes == 0x74797031 || // "typ1"
            firstFourBytes == 0x74746366 // "ttcf": a collection

    /** Whether the start of [content] is that of a font, as [isFont] tells it. */
    fun isFont(content: ByteArray): Boolean =
        content.size >= 4 && isFont((0..3).fold(0) { first, index -> (first shl 8) or (content[index].toInt() and 0xFF) })

    /** The id a font is named by (see [fileName]): the SHA-256 of what it holds, in hex. */
    fun idOf(content: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    /** The name of the file that keeps the font [id], under the [name] it was picked with. */
    fun fileName(id: String, name: String): String = "$id-${clean(name)}"

    /** The id in a stored font file's name, or null when the file names no font. */
    fun idOf(fileName: String): String? {
        if (fileName.length <= ID_LENGTH || fileName[ID_LENGTH] != '-') return null
        val id = fileName.substring(0, ID_LENGTH)
        return id.takeIf { it.all { character -> character in '0'..'9' || character in 'a'..'f' } }
    }

    /** The name a font was picked under, read from its stored file's name. */
    fun nameOf(fileName: String): String = fileName.substring(ID_LENGTH + 1)

    /** A name with nothing in it that a file's name cannot hold, and not too long. */
    fun clean(name: String): String {
        val cleaned = name.replace('/', '_').replace('\u0000', '_').take(NAME_LENGTH).trim()
        return cleaned.ifEmpty { "font" }
    }
}
