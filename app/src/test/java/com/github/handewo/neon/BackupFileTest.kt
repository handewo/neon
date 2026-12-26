package com.github.handewo.neon

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.StringWriter
import java.util.Base64
import java.util.Random
import kotlin.system.measureNanoTime

class BackupFileTest {

    /** A font file as Android tells a font by its start, then whatever. */
    private val fontFile = byteArrayOf(0, 1, 0, 0, 65, 66, 67, 68)

    /** The id that file is named by: the hash of it. */
    private val fontId = FontFiles.idOf(fontFile)

    private val settings = EditorStatus(
        id = 1,
        text = "Hello",
        fontSize = 100,
        fontColor = 0xFFF56C6C.toInt(),
        speed = 200L,
        bgColor = 0xFF686DE0.toInt(),
        cutout = false,
        shadow = 17f,
        orientation = 0,
        verticalMode = false,
        preview = true
    )

    private fun written(backup: Backup): String = StringWriter().also { BackupFile.write(backup, it) }.toString()

    private fun read(text: String): Backup = BackupFile.read(text.byteInputStream())

    /** The settings part of a file, around a line that goes into it. */
    private fun settingsFile(line: String) = "app: Neon\nformat: 1\nsettings:\n  $line\n"

    /** Where a file went wrong, or null when it was read. */
    private fun whereItWentWrong(text: String): String? = try {
        read(text)
        null
    } catch (e: NotABackup) {
        assertEquals(Problem.INVALID, e.problem)
        e.where
    }

    /** A font of [megabytes], random after what makes it a font for Android. */
    private fun bigFont(megabytes: Int): ByteArray {
        val font = ByteArray(megabytes * 1024 * 1024)
        byteArrayOf(0, 1, 0, 0).copyInto(font)
        Random(7).nextBytes(font)
        byteArrayOf(0, 1, 0, 0).copyInto(font)
        return font
    }

    @Test
    fun whatIsWrittenIsReadAgain() {
        val stored = settings.copy(
            text = "Line one\nLine two\r\n  leading, and trailing  ",
            fontSize = 120,
            fontColor = 0xFF102030.toInt(),
            speed = 1500L,
            bgColor = 0xFF333333.toInt(),
            cutout = true,
            shadow = 42.5f,
            orientation = 3,
            verticalMode = true,
            forceScroll = true,
            reverse = true,
            font = fontId,
            bold = true,
            italic = true,
            style = "game_boy_pocket",
            pixelSize = 3,
            preview = false
        )
        val history = listOf(
            settings.toHistoryEntry().copy(
                text = "Quote \" backslash \\ hash # colon: dash - question? at @ tick `",
                bold = true
            ),
            settings.toHistoryEntry().copy(text = "你好 🎉", verticalMode = true, reverse = true, font = fontId, saved = true),
            settings.toHistoryEntry().copy(text = "true", italic = true, style = "game_boy_pocket", pixelSize = 2),
            settings.toHistoryEntry().copy(text = "  12:30  ", speed = 5L, shadow = 0f, orientation = 4)
        )
        val backup = Backup(stored, history, listOf(BackupFont(fontId, "My Font.ttf", fontFile)))

        val again = read(written(backup))

        assertEquals(stored, again.settings)
        // When the entries were shown is not in the file; whether they are saved is.
        assertEquals(history.map { it.toStatus() }, again.history!!.map { it.toStatus() })
        assertEquals(history.map { it.saved }, again.history!!.map { it.saved })
        assertEquals(1, again.fonts.size)
        assertEquals(fontId, again.fonts[0].id)
        assertEquals("My Font.ttf", again.fonts[0].name)
        assertEquals(fontFile.size.toLong(), again.fonts[0].size)
        assertArrayEquals(fontFile, again.fonts[0].bytes())
    }

    @Test
    fun theFileIsYamlThatOneCanReadAndChange() {
        val text = written(Backup(settings, listOf(settings.toHistoryEntry().copy(text = "Welcome")), listOf()))
        assertTrue("a line saying what the file is: $text", text.startsWith("# "))
        val lines = text.trimEnd('\n').lines()
        val expected = listOf(
            "app: \"Neon\"", "format: 1", "settings:",
            "  text: \"Hello\"", "  font_size: 100", "  font_color: \"#F56C6C\"", "  background_color: \"#686DE0\"",
            "  speed: 200", "  shadow: 17.0", "  orientation: \"no\"", "  cutout: false", "  vertical: false",
            "  force_scroll: false", "  reverse: false", "  font: null", "  bold: false", "  italic: false", "  style: \"plain\"", "  pixel_size: 1", "  live_preview: true",
            "history:", "- text: \"Welcome\""
        )
        // The first line is the one that says what the file is.
        assertEquals(expected, lines.drop(1).take(expected.size))
        assertFalse("no fonts, so no fonts in the file", "fonts" in lines)
        // The history does not say whether the box was the preview.
        assertEquals(listOf("  live_preview: true"), lines.filter { it.contains("live_preview") })
        // The style is a word, in quotes as every text is.
        assertEquals(
            listOf("  style: \"game_boy_pocket\""),
            written(Backup(settings.copy(style = "game_boy_pocket"), null)).lines().filter { it.contains("style") }
        )
        // The size of the dots is one of the three there are, as a whole number.
        assertEquals(
            listOf("  pixel_size: ${DotMath.LEVELS}"),
            written(Backup(settings.copy(pixelSize = DotMath.LEVELS), null)).lines().filter { it.contains("pixel_size") }
        )
        assertEquals(DotMath.LEVELS, read(written(Backup(settings.copy(pixelSize = DotMath.LEVELS), null))).settings!!.pixelSize)

        // A long text is one line, whatever is in it.
        val long = "word ".repeat(60).trim()
        assertEquals(listOf("  text: \"$long\""), written(Backup(settings.copy(text = long), null)).lines().filter { it.contains(long) })
    }

    @Test
    fun aPartThatIsNotInTheFileIsNotInWhatIsRead() {
        val none = read(written(Backup(null, null)))
        assertNull(none.settings)
        assertNull(none.history)
        assertTrue(none.fonts.isEmpty())

        // A history with nothing in it is there, as an empty one.
        val empty = read(written(Backup(null, emptyList())))
        assertNull(empty.settings)
        assertEquals(emptyList<HistoryEntry>(), empty.history)
    }

    @Test
    fun whatAFileDoesNotHoldIsWhatAFreshPhoneStartsWith() {
        val again = read(
            "app: Neon\nformat: 1\nfuture: \"a newer version writes this\"\nsettings:\n" +
                "  text: \"Only the text\"\n  another_setting: 3\n"
        )

        assertEquals(
            settings.copy(
                text = "Only the text", fontColor = Defaults.FONT_COLOR, bgColor = Defaults.BG_COLOR,
                fontSize = Defaults.FONT_SIZE, speed = Defaults.SPEED, shadow = Defaults.SHADOW
            ),
            again.settings
        )
        // A sentence of the history the same way.
        val entry = read("app: Neon\nformat: 1\nhistory:\n- text: \"a\"\n").history!!.single()
        assertEquals(
            settings.copy(
                text = "a", fontSize = Defaults.FONT_SIZE, fontColor = Defaults.FONT_COLOR, speed = Defaults.SPEED,
                bgColor = Defaults.BG_COLOR, shadow = Defaults.SHADOW
            ),
            entry.toStatus()
        )
    }

    @Test
    fun aColorIsReadFromItsLongCodeOrItsShortOne() {
        assertEquals(SwatchColors.parse("#F56"), read(settingsFile("font_color: \"#F56\"")).settings!!.fontColor)
        assertEquals(SwatchColors.parse("686DE0"), read(settingsFile("background_color: 686DE0")).settings!!.bgColor)
        // The settings as they are written read as they were.
        assertEquals(settings.fontColor, read(settingsFile("font_color: \"#F56C6C\"")).settings!!.fontColor)
    }

    @Test
    fun anOrientationIsAWordOrANumber() {
        for ((index, word) in listOf("no", "portrait", "landscape", "reverse_portrait", "reverse_landscape").withIndex()) {
            assertEquals("$word is $index", index, read(settingsFile("orientation: \"$word\"")).settings!!.orientation)
            assertEquals("$index is $index", index, read(settingsFile("orientation: $index")).settings!!.orientation)
        }
        assertEquals("settings.orientation", whereItWentWrong(settingsFile("orientation: \"sideways\"")))
        assertEquals("settings.orientation", whereItWentWrong(settingsFile("orientation: 5")))
    }

    @Test
    fun aWrongValueSaysWhereItIs() {
        val cases = listOf(
            "settings: 5" to "settings",
            "history: 5" to "history",
            "fonts: 5" to "fonts",
            "history:\n  - \"a sentence\"" to "history[0]",
            "history:\n  - text: \"a\"\n    bold: 1" to "history[0].bold",
            "history:\n  - text: \"a\"\n    reverse: 1" to "history[0].reverse",
            "history:\n  - text: \"a\"\n    saved: 1" to "history[0].saved",
            "history:\n  - text: \"a\"\n    style: retro" to "history[0].style",
            "history:\n  - text: \"a\"\n    style: 5" to "history[0].style",
            "history:\n  - text: \"a\"\n    pixel_size: 5" to "history[0].pixel_size",
            "fonts:\n  - \"a font\"" to "fonts[0]",
            "fonts:\n  - file: \"AAAA\"" to "fonts[0].id",
            "fonts:\n  - id: \"$fontId\"\n    name: 7\n    file: \"AAAA\"" to "fonts[0].name",
            "fonts:\n  - id: \"$fontId\"\n    file: \"not base64!\"" to "fonts[0].file",
            "fonts:\n  - id: \"$fontId\"\n    file: \"${Base64.getEncoder().encodeToString("<html>".toByteArray())}\"" to "fonts[0].file",
            "fonts:\n  - id: \"${"0".repeat(64)}\"\n    file: \"${Base64.getEncoder().encodeToString(fontFile)}\"" to "fonts[0].file",
            "fonts:\n  - id: \"$fontId\"\n    name: \"font\"" to "fonts[0].file",
            // What the reader puts in the place of a font's lines, written by hand, names no font.
            "fonts:\n  - id: \"$fontId\"\n    file: \"block:0\"" to "fonts[0].file",
            // A block that is no font.
            "fonts:\n  - id: \"$fontId\"\n    file: |-\n        !!!!\n" to "fonts[0].file"
        )
        for ((part, where) in cases) {
            assertEquals(part, where, whereItWentWrong("app: Neon\nformat: 1\n$part\n"))
        }

        val settingsCases = listOf(
            "text: 12:30", "text: no", "text: 2001-12-14", "text: [a, b]",
            "font_size: big", "font_size: 12.5", "font_size: 0", "font_size: -1", "font_size: 99999999999",
            "speed: fast", "speed: 0", "speed: 1.5",
            "shadow: soft", "shadow: -1", "shadow: .inf", "shadow: .nan",
            "font_color: \"#12\"", "font_color: red", "font_color: 0",
            "background_color: [1, 2]",
            "cutout: maybe", "vertical: 1", "force_scroll: \"on\"", "reverse: \"on\"", "bold: nullish", "live_preview: 0",
            "font: abc", "font: 12",
            // A style this version does not know is refused, not read as Plain.
            "style: retro", "style: 5", "style: true",
            // A size of dot there is not is refused too: nothing is imported other than it was written.
            "pixel_size: 0", "pixel_size: 5", "pixel_size: 1.5", "pixel_size: \"2\""
        )
        for (line in settingsCases) {
            assertEquals(line, "settings.${line.substringBefore(':')}", whereItWentWrong(settingsFile(line)))
        }
    }

    @Test
    fun anotherFileIsNoBackup() {
        for (text in listOf(
            "", " ", "just text", "- a\n- b", "a: b: c", "[a, b]",
            "app: Other\nformat: 1", "format: 1", "app: Neon", "app: Neon\nformat: x", "app: Neon\nformat: 0", "app: Neon\nformat: 1.5",
            // A key written twice could hide which value was meant.
            "app: Neon\napp: Neon\nformat: 1",
            "app: Neon\nformat: 1\nsettings:\n  text: \"a\"\n  text: \"b\""
        )) {
            try {
                read(text)
                fail("read \"$text\"")
            } catch (e: NotABackup) {
                assertEquals("\"$text\"", Problem.NOT_A_BACKUP, e.problem)
            }
        }
    }

    @Test
    fun aFileOfANewerVersionSaysSo() {
        try {
            read("app: Neon\nformat: ${BackupFile.FORMAT + 1}\n")
            fail("read a newer file")
        } catch (e: NotABackup) {
            assertEquals(Problem.NEWER, e.problem)
        }
    }

    @Test
    fun yamlWrittenByHandIsRead() {
        val again = read(
            """
            # My sentences, to bring into the app
            app: 'Neon'       # the app it is for
            format: 1
            settings:
              text: |-
                line one
                line two
              font_size: 80   # a comment
              font_color: '#F56'
              speed: 200
              shadow: 30
              orientation: portrait
              cutout: yes
              vertical: off
              bold: "true"
              italic: "FALSE"
            history:
            - text: Welcome
            - text: "second"
              font: null
            """.trimIndent()
        )

        val stored = again.settings!!
        assertEquals("line one\nline two", stored.text)
        assertEquals(80, stored.fontSize)
        assertEquals(SwatchColors.parse("#F56"), stored.fontColor)
        assertEquals(1, stored.orientation)
        assertTrue(stored.cutout)
        assertFalse(stored.verticalMode)
        assertTrue(stored.bold)
        assertFalse(stored.italic)
        assertEquals(listOf("Welcome", "second"), again.history!!.map { it.text })
    }

    @Test
    fun aSentenceWithNothingInItIsLeftOut() {
        val again = read(
            "app: Neon\nformat: 1\nhistory:\n" +
                "  - text: \" \"\n  - text: \"kept\"\n  - font_size: 80\n  - text: \"kept too\"\n"
        )
        assertEquals(listOf("kept", "kept too"), again.history!!.map { it.text })
    }

    @Test
    fun aFontsValueBrokenOverLinesIsRead() {
        val coded = Base64.getEncoder().encodeToString(fontFile)
        val again = read(
            "app: Neon\nformat: 1\nfonts:\n  - id: \"$fontId\"\n    name: \"Broken.ttf\"\n" +
                "    file: \"${coded.substring(0, 4)}\n\n      ${coded.substring(4)}\"\n"
        )
        assertEquals(1, again.fonts.size)
        assertEquals("Broken.ttf", again.fonts[0].name)
        assertArrayEquals(fontFile, again.fonts[0].bytes())
    }

    @Test
    fun whatTheUserSavedIsInAFileAndComesBackSaved() {
        val history = listOf(
            settings.toHistoryEntry().copy(text = "Kept for good", saved = true),
            settings.toHistoryEntry().copy(text = "Shown once")
        )
        val text = written(Backup(null, history))
        assertEquals("said of one entry, after its settings", listOf("  saved: true"), text.lines().filter { it == "  saved: true" })
        assertEquals(listOf(true, false), read(text).history!!.map { it.saved })

        // Written by hand: said, or not said, which is not saved.
        val hand = "app: Neon\nformat: 1\nhistory:\n- text: \"a\"\n  saved: true\n- text: \"b\"\n- text: \"c\"\n  saved: no\n"
        assertEquals(listOf(true, false, false), read(hand).history!!.map { it.saved })

        // The settings are never saved or not: that is an entry's alone.
        assertFalse(written(Backup(settings, null)).contains("saved"))
    }

    @Test
    fun anOrientationOutOfTheListIsWrittenAsTheNearestOne() {
        // The editor shows such a one as the nearest it has, and so does the file.
        fun orientationLine(orientation: Int) =
            written(Backup(settings.copy(orientation = orientation), null)).lines().single { it.contains("orientation") }
        assertEquals("  orientation: \"reverse_landscape\"", orientationLine(9))
        assertEquals("  orientation: \"no\"", orientationLine(-2))
    }

    // ---- fonts ----

    @Test
    fun aFontIsWrittenAsLinesOf76CharactersAndReadBackAsItWas() {
        val font = bigFont(1) // A megabyte and a bit over, so that the last line is a short one.
        val text = written(Backup(null, null, listOf(BackupFont(FontFiles.idOf(font), "Big.ttf", font))))
        val lines = text.lines()
        val header = lines.indexOf("  file: |-")

        assertEquals(
            listOf("app: \"Neon\"", "format: 1", "fonts:", "- id: \"${FontFiles.idOf(font)}\"", "  name: \"Big.ttf\"", "  file: |-"),
            // The first line says what the file is.
            lines.drop(1).take(header)
        )
        val fileLines = lines.drop(header + 1).filter { it.isNotEmpty() }
        assertTrue("many lines: ${fileLines.size}", fileLines.size > 10_000)
        assertEquals("every line but the last is 76 characters, in by four", emptyList<String>(), fileLines.dropLast(1).filter { it.length != 80 })
        assertTrue("the last line is the rest, with what closes the last group: ${fileLines.last().length}", fileLines.last().length in 5..80)

        val again = read(text)
        assertArrayEquals(font, again.fonts.single().bytes())
    }

    @Test
    fun aFontOfManyMegabytesIsReadInNoTime() {
        // The owner's font made a file of 29 million characters, which the YAML library read for minutes.
        val font = bigFont(22)
        val file = File.createTempFile("neon-backup", ".yaml").apply { deleteOnExit() }
        val writing = measureNanoTime {
            file.bufferedWriter().use { BackupFile.write(Backup(null, null, listOf(BackupFont(FontFiles.idOf(font), "Huge.ttf", font))), it) }
        }
        val reading = measureNanoTime {
            val again = file.inputStream().use { BackupFile.read(it) }
            assertEquals(font.size.toLong(), again.fonts.single().size)
            assertArrayEquals(font, again.fonts.single().bytes())
        }
        println("a font of ${font.size / 1024 / 1024} MB: written in ${writing / 1_000_000} ms, read in ${reading / 1_000_000} ms")
        assertTrue("a file of many megabytes reads in seconds on a computer, so in a few more on a phone: ${reading / 1_000_000} ms", reading < 20_000_000_000L)
        file.delete()
    }

    @Test
    fun aLineTooLongIsRefusedAtOnce() {
        // One long line takes the YAML library longer and longer the further it gets.
        val tooLong = "app: Neon\nformat: 1\nsettings:\n  text: \"" + "a".repeat(BackupFile.LINE_LIMIT) + "\"\n"
        val reading = measureNanoTime {
            try {
                read(tooLong)
                fail("read a line too long")
            } catch (e: NotABackup) {
                assertEquals(Problem.TOO_LONG_A_LINE, e.problem)
            }
        }
        assertTrue("refused in no time: ${reading / 1_000_000} ms", reading < 5_000_000_000L)
        // A line of exactly that length is read, slowly but not for minutes.
        assertEquals(BackupFile.LINE_LIMIT - 10, read("app: Neon\nformat: 1\nsettings:\n  text: \"" + "a".repeat(BackupFile.LINE_LIMIT - 10) + "\"\n").settings!!.text.length)
    }

    @Test
    fun moreSettingsAndHistoryThanAnyPhoneHoldsIsSaidToBeTooLarge() {
        // The fonts are not counted: they can be large. The rest is held whole to be read, so it is bounded.
        val entry = "- text: \"" + "a".repeat(900_000) + "\"\n"
        try {
            read("app: Neon\nformat: 1\nhistory:\n" + entry.repeat(5))
            fail("read more text than the limit")
        } catch (e: NotABackup) {
            assertEquals(Problem.TOO_LARGE, e.problem)
        }
        // Nearly the limit is read, in a second or two.
        assertEquals(4, read("app: Neon\nformat: 1\nhistory:\n" + entry.repeat(4)).history!!.size)
    }

    @Test
    fun aFontsFileIsReadFromAnyKindOfBlockAndAnyIndentation() {
        val coded = Base64.getEncoder().encodeToString(fontFile)
        fun linesOf(width: Int, end: String = "\n", indent: String = "    ") =
            coded.chunked(width).joinToString(end) { "$indent$it" } + end
        val files = listOf(
            "fonts:\n- id: \"$fontId\"\n  name: \"a.ttf\"\n  file: |-\n" + linesOf(76),
            "fonts:\n- id: \"$fontId\"\n  name: \"b.ttf\"\n  file: | # a comment after it\n" + linesOf(5),
            // A folded block, in lines that are no multiple of four characters.
            "fonts:\n- id: \"$fontId\"\n  name: \"c.ttf\"\n  file: >-\n" + linesOf(70),
            // The indent indicator says how far in the file is: two more than the key.
            "fonts:\n  - id: \"$fontId\"\n    name: \"d.ttf\"\n    file: |2-\n" + linesOf(76, indent = "        "),
            // With the line ends of Windows, an empty line in it, and no line end at the end.
            "fonts:\r\n- id: \"$fontId\"\r\n  name: \"e.ttf\"\r\n  file: |-\r\n    ${coded.substring(0, 6)}\r\n\r\n    ${coded.substring(6)}"
        )
        for (file in files) {
            val again = read("app: Neon\nformat: 1\n$file")
            assertEquals("one font read", 1, again.fonts.size)
            assertArrayEquals(fontFile, again.fonts[0].bytes())
        }
    }

    @Test
    fun aSentenceWithALineThatLooksLikeAFontsFileKeepsIt() {
        // Only under the file's `fonts` does `file: |-` begin a font file; a text may hold that line.
        val again = read(
            "app: Neon\nformat: 1\nhistory:\n- text: |-\n    line one\n    file: |-\n    line three\n  font_size: 80\n"
        )
        assertEquals("line one\nfile: |-\nline three", again.history!!.single().text)
    }

    @Test
    fun aFileInUnicodeWithItsMarkIsRead() {
        val text = "app: Neon\nformat: 1\nsettings:\n  text: \"你好\"\n"
        assertEquals("你好", read("\uFEFF$text").settings!!.text)
        fun readBytes(bytes: ByteArray) = BackupFile.read(bytes.inputStream()).settings!!.text
        assertEquals("你好", readBytes(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)))
        assertEquals("你好", readBytes(byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + text.toByteArray(Charsets.UTF_16BE)))
    }

    @Test
    fun aFontIsReadFromAFileAndNotHeldToBeWritten() {
        // A font that is written comes from wherever it is kept: it is read as the lines are made, not before.
        val font = bigFont(1)
        val file = File.createTempFile("neon-font", ".ttf").apply { writeBytes(font); deleteOnExit() }
        var opened = 0
        val fromFile = BackupFont(FontFiles.idOf(font), "FromFile.ttf", file.length()) { opened++; file.inputStream() }
        assertEquals(0, opened)
        val text = written(Backup(null, null, listOf(fromFile)))
        assertEquals("read once, as the file was written", 1, opened)
        assertArrayEquals(font, read(text).fonts.single().bytes())
        file.delete()
    }

    private fun ByteArray.inputStream() = ByteArrayInputStream(this)
}
