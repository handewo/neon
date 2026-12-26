package com.github.handewo.neon

import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import org.yaml.snakeyaml.error.YAMLException
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.PushbackInputStream
import java.io.Reader
import java.io.Writer
import java.util.Base64

/**
 * A font file in a backup, with the id that the settings and the history name it by. Its content
 * is read through [open] when it is used, so that a font of many megabytes is not held whole in
 * memory while a backup is written.
 */
class BackupFont(val id: String, val name: String, val size: Long, private val opening: () -> InputStream) {
    constructor(id: String, name: String, file: ByteArray) : this(id, name, file.size.toLong(), { ByteArrayInputStream(file) })

    fun open(): InputStream = opening()

    /** The whole font, to store one that was read. */
    fun bytes(): ByteArray = opening().use { it.readBytes() }
}

/**
 * What a backup holds. [settings] and [history] are null when the file does not hold that part,
 * or nobody chose it. [fonts] are the font files the two are drawn in.
 */
class Backup(
    val settings: EditorStatus?,
    /** Configurations that were put on display, the newest first. */
    val history: List<HistoryEntry>?,
    val fonts: List<BackupFont> = listOf()
)

/** What is wrong with a file that is no backup this version of the app can read. */
enum class Problem {
    /** It is no backup of this app: not a YAML mapping that says so. */
    NOT_A_BACKUP,

    /** It was written by a newer version of the app. */
    NEWER,

    /** Something in it has the wrong type or value. */
    INVALID,

    /** It is larger than the app reads. */
    TOO_LARGE,

    /** A line of it is longer than the app reads, which keeps a file from being read for minutes. */
    TOO_LONG_A_LINE
}

/** A file that is no backup this version can read; [where] names the place in it that is wrong. */
class NotABackup(val problem: Problem, val where: String = "") : Exception("$problem $where".trim())

/**
 * The backup file, in YAML, for Export and Import (issue #4). It holds up to three parts, each of
 * which can be exported and imported by itself:
 *
 * - `settings`, the editor's settings with its text;
 * - `history`, the configurations that were put on display, the newest first;
 * - `fonts`, the font files the two are drawn in, as lines of base64.
 *
 * Every text is written in double quotes on one line, and every color as its code. What a file
 * does not hold of the settings is what a phone that has stored nothing starts with ([Defaults]),
 * so that a file of an older or newer version still reads. What it holds in the wrong type makes
 * the whole file refused with the place it went wrong, so that nothing is imported other than it
 * was written.
 *
 * The file is written without a YAML library, line by line, so that nothing large is held whole.
 * It is read with one (SnakeYAML), but not the fonts: the YAML library reads a value on one line
 * by copying all it has read so far each time it reads more, which took minutes on a phone for a
 * font of 29 million characters. So the lines of a font are decoded as they come, and a line
 * longer than [LINE_LIMIT] is refused.
 *
 * Kept free of Android calls, so that it can be unit-tested on the host.
 */
object BackupFile {
    const val APP = "Neon"
    const val FORMAT = 1

    /** The longest line the app reads, in characters. A text is one line, and no text is that long. */
    internal const val LINE_LIMIT = 1_000_000

    /** The most a file may hold, in characters. Fonts can be large. */
    internal const val FILE_LIMIT = 128L * 1024 * 1024

    /** The most one font in a file may hold, in bytes. */
    internal const val FONT_LIMIT = 48L * 1024 * 1024

    /**
     * The most of the settings and the history a file may hold, in characters. The fonts are not
     * counted: they can be large, and are not held whole.
     */
    internal const val DOCUMENT_LIMIT = 4_000_000

    /** Characters of a font's base64 on a line: 57 bytes make 76. */
    private const val LINE = 76

    /** The orientations as the file names them, in the order of `orientation_options`. */
    private val ORIENTATIONS = listOf("no", "portrait", "landscape", "reverse_portrait", "reverse_landscape")

    private val FONT_ID = Regex("[0-9a-f]{64}")

    /** The start of the `fonts` part of the file. */
    private val FONTS = Regex("^fonts\\s*:")

    /** A font file written as a block of lines: `file: |-`, with whatever follows the indicators. */
    private val FILE_BLOCK = Regex("^\\s*file\\s*:\\s*[|>][-+0-9]*\\s*(?:#.*)?$")

    /** What the document gets in the place of a font's lines, till the font is looked for. */
    private const val MARK = "block:"

    fun write(backup: Backup, out: Writer) {
        out.write("# A backup of $APP. Bring it back through Import in the app's menu.\n")
        out.field("", "app", APP)
        out.write("format: $FORMAT\n")
        backup.settings?.let { status ->
            out.write("settings:\n")
            write(out, status, withPreview = true)
        }
        // The history does not say whether the box was the preview, so the file does not either.
        backup.history?.let { history ->
            // A history with nothing in it is in the file, as an empty one.
            out.write(if (history.isEmpty()) "history: []\n" else "history:\n")
            // What the user saved is said, so that a backup brings it back saved.
            for (entry in history) write(out, entry)
        }
        if (backup.fonts.isNotEmpty()) {
            out.write("fonts:\n")
            for (font in backup.fonts) write(out, font)
        }
    }

    /** Reads the backup in [input], or tells why it is none. */
    @Throws(IOException::class)
    fun read(input: InputStream): Backup {
        val cut = CutOut()
        try {
            cut.read(input)
        } catch (e: IllegalArgumentException) {
            // Base64 that is not.
            throw NotABackup(Problem.INVALID, "fonts[${cut.files.lastIndex}].file")
        }
        val root = try {
            val loader = LoaderOptions().apply {
                isAllowDuplicateKeys = false
                // The document was bounded as the file was read; the library's own limit is lower.
                codePointLimit = DOCUMENT_LIMIT * 2
            }
            Yaml(SafeConstructor(loader)).load<Any?>(cut.document.toString()) as? Map<*, *>
        } catch (e: YAMLException) {
            // No YAML, a key written twice, or more nesting or aliases than the library reads.
            null
        } ?: throw NotABackup(Problem.NOT_A_BACKUP)

        if (root["app"] != APP) throw NotABackup(Problem.NOT_A_BACKUP)
        val format = (root["format"] as? Number)?.toDouble()
        if (format == null || format < 1 || format != Math.rint(format)) throw NotABackup(Problem.NOT_A_BACKUP)
        if (format > FORMAT) throw NotABackup(Problem.NEWER)

        val settings = when (val value = root["settings"]) {
            null -> null
            is Map<*, *> -> Section(value, "settings").status()
            else -> throw NotABackup(Problem.INVALID, "settings")
        }
        // A sentence with nothing in it cannot be put on display, so the history does not get it.
        val history = when (val value = root["history"]) {
            null -> null
            is List<*> -> value.mapIndexed { index, item ->
                Section(mapping(item, "history[$index]"), "history[$index]").entry()
            }.filterNot { it.text.isBlank() }
            else -> throw NotABackup(Problem.INVALID, "history")
        }
        val fonts = when (val value = root["fonts"]) {
            null -> listOf()
            is List<*> -> value.mapIndexed { index, item -> font(mapping(item, "fonts[$index]"), "fonts[$index]", cut.files) }
            else -> throw NotABackup(Problem.INVALID, "fonts")
        }
        return Backup(settings, history, fonts)
    }

    private fun mapping(value: Any?, where: String): Map<*, *> =
        value as? Map<*, *> ?: throw NotABackup(Problem.INVALID, where)

    /**
     * One mapping of the file that holds a font. The id has to be what the file is named by, the
     * hash of what it holds, or the settings would not find the font once it is stored.
     */
    private fun font(section: Map<*, *>, where: String, files: List<ByteArrayOutputStream>): BackupFont {
        val part = Section(section, where)
        val id = part.string("id").takeIf { FONT_ID.matches(it) } ?: throw NotABackup(Problem.INVALID, "$where.id")
        if (section["name"] != null && section["name"] !is String) throw NotABackup(Problem.INVALID, "$where.name")
        val name = section["name"] as? String ?: "font"
        val coded = part.string("file")
        // A file that came as a block of lines was decoded while the file was read. One that came
        // as a single value, so a small one, is decoded here.
        val mark = Regex("$MARK([0-9]+)").matchEntire(coded)
        val file = if (mark != null) {
            files.getOrNull(mark.groupValues[1].toInt())?.toByteArray() ?: throw NotABackup(Problem.INVALID, "$where.file")
        } else {
            try {
                Base64.getMimeDecoder().decode(coded)
            } catch (e: IllegalArgumentException) {
                throw NotABackup(Problem.INVALID, "$where.file")
            }
        }
        if (file.size > FONT_LIMIT || file.size < 4 || !FontFiles.isFont(file) || FontFiles.idOf(file) != id) {
            throw NotABackup(Problem.INVALID, "$where.file")
        }
        return BackupFont(id, name, file)
    }

    // ---- writing ----

    /** The settings as the file lists them, in the types the file holds. */
    private fun EditorStatus.fields(withPreview: Boolean): List<Pair<String, Any?>> = listOf(
        "text" to text,
        "font_size" to fontSize,
        "font_color" to SwatchColors.codeOf(fontColor),
        "background_color" to SwatchColors.codeOf(bgColor),
        "speed" to speed,
        "shadow" to (shadow.takeIf { it.isFinite() && it >= 0f } ?: 0f),
        "orientation" to ORIENTATIONS[orientation.coerceIn(0, ORIENTATIONS.lastIndex)],
        "cutout" to cutout,
        "vertical" to verticalMode,
        "force_scroll" to forceScroll,
        "reverse" to reverse,
        "font" to font,
        "bold" to bold,
        "italic" to italic,
        "style" to style,
        "pixel_size" to pixelSize
    ) + if (withPreview) listOf("live_preview" to preview) else emptyList()

    /** The editor's settings, indented two spaces. */
    private fun write(out: Writer, status: EditorStatus, withPreview: Boolean) {
        for (field in status.fields(withPreview)) out.field("  ", field.first, field.second)
    }

    /** A history entry: its settings begin right after the dash of its list item. */
    private fun write(out: Writer, entry: HistoryEntry) {
        // The history does not say whether the box was the preview, so the file does not either.
        val fields = entry.toStatus().fields(withPreview = false) + ("saved" to entry.saved)
        for ((index, field) in fields.withIndex()) out.field(if (index == 0) "- " else "  ", field.first, field.second)
    }

    private fun Writer.field(prefix: String, name: String, value: Any?) {
        write(prefix)
        write(name)
        write(": ")
        when (value) {
            null -> write("null")
            is String -> write(quoted(value))
            // A number, true or false. A float is written as 17.0, which keeps it a float when read.
            else -> write(value.toString())
        }
        write("\n")
    }

    /** A text in double quotes on one line, with escaped what cannot be in a quoted text as it is. */
    private fun quoted(text: String): String {
        val out = StringBuilder(text.length + 2).append('"')
        for (character in text) {
            when (character) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                else -> when {
                    // What YAML does not allow in a quoted text as it is.
                    character < ' ' || character in '\u007F'..'\u009F' || character == '\u2028' || character == '\u2029' || character == '\uFEFF' ->
                        out.append("\\u").append(character.code.toString(16).uppercase().padStart(4, '0'))
                    else -> out.append(character)
                }
            }
        }
        return out.append('"').toString()
    }

    /**
     * A font as a block of lines of base64, 76 characters each. The file is read as it is
     * written, a buffer at a time.
     */
    private fun write(out: Writer, font: BackupFont) {
        out.field("- ", "id", font.id)
        out.field("  ", "name", font.name)
        out.write("  file: |-\n")
        font.open().use { input ->
            val encoder = Base64.getEncoder()
            val buffer = ByteArray(57 * 1024)
            while (true) {
                var held = 0
                while (held < buffer.size) {
                    val count = input.read(buffer, held, buffer.size - held)
                    if (count < 0) break
                    held += count
                }
                if (held == 0) break
                val coded = encoder.encodeToString(if (held == buffer.size) buffer else buffer.copyOf(held))
                var start = 0
                while (start < coded.length) {
                    out.write("    ")
                    out.write(coded.substring(start, minOf(coded.length, start + LINE)))
                    out.write("\n")
                    start += LINE
                }
                if (held < buffer.size) break
            }
        }
    }

    // ---- reading ----

    /**
     * The file as read, with the font files cut out: [document] is what the YAML library is
     * given, with a mark in the place of each font's lines, and [files] holds what the marks
     * stand for, decoded as the lines came.
     */
    private class CutOut {
        val document = StringBuilder()
        val files = ArrayList<ByteArrayOutputStream>()

        fun read(input: InputStream) {
            readerOf(input).use { reader ->
                val chars = CharArray(8192)
                val line = StringBuilder()
                var block: Decoding? = null
                var inFonts = false
                var afterCr = false
                var total = 0L

                /** A line for the YAML library. The settings and the history are held whole, so they are bounded. */
                fun keep(text: String) {
                    document.append(text).append('\n')
                    if (document.length > DOCUMENT_LIMIT) throw NotABackup(Problem.TOO_LARGE)
                }

                fun endLine() {
                    val text = line.toString()
                    line.setLength(0)
                    val indent = text.indexOfFirst { it != ' ' }.let { if (it < 0) text.length else it }
                    val open = block
                    // A line of a font file: blank, or indented deeper than the key it belongs to.
                    if (open != null && (text.isBlank() || indent > open.indent)) {
                        open.add(text.trim())
                        return
                    }
                    open?.end()
                    block = null
                    if (text.isBlank() || text.startsWith("#")) {
                        keep(text)
                        return
                    }
                    // The items of the file's lists start at the edge too, and change nothing.
                    if (indent == 0 && !text.startsWith("-")) inFonts = FONTS.containsMatchIn(text)
                    // Only under the file's `fonts` is `file` a font: a sentence's text may hold such a line.
                    if (inFonts && indent > 0 && FILE_BLOCK.containsMatchIn(text)) {
                        files += ByteArrayOutputStream()
                        document.append(" ".repeat(indent)).append("file: \"").append(MARK).append(files.lastIndex).append("\"\n")
                        block = Decoding(indent, files.last())
                    } else {
                        keep(text)
                    }
                }

                while (true) {
                    val count = reader.read(chars)
                    if (count < 0) break
                    for (index in 0 until count) {
                        val character = chars[index]
                        if (total == 0L && character == '\uFEFF') {
                            // The mark of a file in Unicode is no text.
                            total = 1
                            continue
                        }
                        if (++total > FILE_LIMIT) throw NotABackup(Problem.TOO_LARGE)
                        if (character == '\n' || character == '\r') {
                            // A line ends with one of the two, or with both.
                            if (character != '\n' || !afterCr) endLine()
                            afterCr = character == '\r'
                        } else {
                            afterCr = false
                            if (line.length >= LINE_LIMIT) throw NotABackup(Problem.TOO_LONG_A_LINE)
                            line.append(character)
                        }
                    }
                }
                if (line.isNotEmpty()) endLine()
                block?.end()
            }
        }
    }

    /** The lines of one font file, decoded as they come. */
    private class Decoding(val indent: Int, private val into: ByteArrayOutputStream) {
        private val pending = StringBuilder()
        private val decoder = Base64.getMimeDecoder()

        fun add(line: String) {
            pending.append(line)
            // Whole groups of four characters are decoded as there are enough of them.
            if (pending.length >= 64 * 1024) decode()
        }

        fun end() {
            decode()
            if (pending.isEmpty()) return
            val rest = pending.toString()
            pending.setLength(0)
            into.write(decoder.decode(rest))
            checkSize()
        }

        private fun decode() {
            val end = pending.length - pending.length % 4
            if (end == 0) return
            val chunk = pending.substring(0, end)
            pending.delete(0, end)
            into.write(decoder.decode(chunk))
            checkSize()
        }

        private fun checkSize() {
            if (into.size() > FONT_LIMIT) throw NotABackup(Problem.TOO_LARGE)
        }
    }

    /** The file as characters: UTF-8, unless it starts with the mark of UTF-16. */
    private fun readerOf(input: InputStream): Reader {
        val pushed = PushbackInputStream(input, 4)
        val first = ByteArray(4)
        var read = 0
        while (read < first.size) {
            val count = pushed.read(first, read, first.size - read)
            if (count < 0) break
            read += count
        }
        fun byteAt(index: Int) = first[index].toInt() and 0xFF
        // How many bytes the mark takes, and what the rest is written in.
        val (mark, charset) = when {
            read >= 2 && byteAt(0) == 0xFF && byteAt(1) == 0xFE -> 2 to Charsets.UTF_16LE
            read >= 2 && byteAt(0) == 0xFE && byteAt(1) == 0xFF -> 2 to Charsets.UTF_16BE
            read >= 3 && byteAt(0) == 0xEF && byteAt(1) == 0xBB && byteAt(2) == 0xBF -> 3 to Charsets.UTF_8
            else -> 0 to Charsets.UTF_8
        }
        if (read > mark) pushed.unread(first, mark, read - mark)
        return InputStreamReader(pushed, charset)
    }

    /** One mapping of the file that holds a configuration, in the types the app keeps them in. */
    private class Section(private val map: Map<*, *>, private val where: String) {

        /** The editor's settings. */
        fun status() = EditorStatus(
            id = 1,
            text = text("text"),
            fontSize = whole("font_size", 1, 100_000, Defaults.FONT_SIZE.toLong()).toInt(),
            fontColor = color("font_color", Defaults.FONT_COLOR),
            speed = whole("speed", 1, 10_000_000, Defaults.SPEED),
            bgColor = color("background_color", Defaults.BG_COLOR),
            cutout = flag("cutout", false),
            shadow = fraction("shadow", Defaults.SHADOW),
            orientation = orientation("orientation"),
            verticalMode = flag("vertical", false),
            forceScroll = flag("force_scroll", false),
            reverse = flag("reverse", false),
            font = font("font"),
            bold = flag("bold", false),
            italic = flag("italic", false),
            style = style("style"),
            pixelSize = pixelSize("pixel_size"),
            preview = flag("live_preview", true)
        )

        /** One configuration that was put on display. When that was is not in the file. */
        fun entry() = HistoryEntry(
            text = text("text"),
            fontSize = whole("font_size", 1, 100_000, Defaults.FONT_SIZE.toLong()).toInt(),
            fontColor = color("font_color", Defaults.FONT_COLOR),
            speed = whole("speed", 1, 10_000_000, Defaults.SPEED),
            bgColor = color("background_color", Defaults.BG_COLOR),
            cutout = flag("cutout", false),
            shadow = fraction("shadow", Defaults.SHADOW),
            orientation = orientation("orientation"),
            verticalMode = flag("vertical", false),
            forceScroll = flag("force_scroll", false),
            reverse = flag("reverse", false),
            font = font("font"),
            bold = flag("bold", false),
            italic = flag("italic", false),
            style = style("style"),
            pixelSize = pixelSize("pixel_size"),
            saved = flag("saved", false),
            shownAt = 0L
        )

        /**
         * The text. It has to be written as text: a number would be read as one, and so would a
         * word like "no", and then it would not come back as it was.
         */
        private fun text(key: String): String = when (val value = map[key]) {
            null -> ""
            is String -> value
            else -> invalid(key)
        }

        /** Text that has to be there. */
        fun string(key: String): String = map[key] as? String ?: invalid(key)

        private fun flag(key: String, default: Boolean): Boolean = when (val value = map[key]) {
            null -> default
            is Boolean -> value
            "true", "True", "TRUE" -> true
            "false", "False", "FALSE" -> false
            else -> invalid(key)
        }

        /** A setting that is a whole number. */
        private fun whole(key: String, least: Long, most: Long, default: Long): Long {
            val value = map[key] ?: return default
            val number = (value as? Number)?.toDouble() ?: invalid(key)
            if (!number.isFinite() || number < least || number > most || number != Math.rint(number)) invalid(key)
            return number.toLong()
        }

        /** A setting that is a fraction, the shadow. */
        private fun fraction(key: String, default: Float): Float {
            val value = map[key] ?: return default
            val number = (value as? Number)?.toDouble() ?: invalid(key)
            if (!number.isFinite() || number < 0 || number > 10_000) invalid(key)
            return number.toFloat()
        }

        /** A color, as the picker writes its code. */
        private fun color(key: String, default: Int): Int {
            val value = map[key] ?: return default
            return SwatchColors.parse(value as? String ?: invalid(key)) ?: invalid(key)
        }

        /** The id of a font file, or null for the phone's own font. */
        private fun font(key: String): String? {
            val value = map[key] ?: return null
            return (value as? String)?.takeIf { FONT_ID.matches(it) } ?: invalid(key)
        }

        /** The orientation, as the file names it or as the app keeps it. */
        private fun orientation(key: String): Int {
            val value = map[key] ?: return 0
            return when (value) {
                is String -> ORIENTATIONS.indexOf(value).takeIf { it >= 0 } ?: invalid(key)
                is Number -> whole(key, 0, (ORIENTATIONS.lastIndex).toLong(), 0).toInt()
                else -> invalid(key)
            }
        }

        /**
         * The style, as the file names it. A style this version does not know is refused rather than
         * read as Plain, as an unknown orientation word is: nothing is imported other than it was
         * written, and a newer version's style kept as Plain would be lost.
         */
        /** The size of the dots, one of those there are. A size there is not makes the file invalid, as a wrong type does. */
        private fun pixelSize(key: String): Int =
            whole(key, DotMath.SMALLEST.toLong(), DotMath.LEVELS.toLong(), DotMath.SMALLEST.toLong()).toInt()

        private fun style(key: String): String {
            val value = map[key] ?: return DisplayStyle.PLAIN.id
            return (value as? String)?.takeIf { word -> DisplayStyle.entries.any { it.id == word } } ?: invalid(key)
        }

        private fun invalid(key: String): Nothing = throw NotABackup(Problem.INVALID, "$where.$key")
    }
}
