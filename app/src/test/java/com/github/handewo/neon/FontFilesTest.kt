package com.github.handewo.neon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FontFilesTest {

    private val id = "0123456789abcdef".repeat(4)

    @Test
    fun aFileIsAFontByItsFirstFourBytes() {
        // TrueType, OpenType, the old spellings of it, and a collection of fonts.
        assertTrue(FontFiles.isFont(0x00010000))
        assertTrue(FontFiles.isFont(0x4F54544F)) // "OTTO"
        assertTrue(FontFiles.isFont(0x74727565)) // "true"
        assertTrue(FontFiles.isFont(0x74797031)) // "typ1"
        assertTrue(FontFiles.isFont(0x74746366)) // "ttcf"

        // A WOFF file, a picture, an archive, a page and an empty file are none that Android
        // draws with.
        assertFalse(FontFiles.isFont(0x774F4646)) // "wOFF"
        assertFalse(FontFiles.isFont(0x89504E47.toInt()))
        assertFalse(FontFiles.isFont(0x504B0304))
        assertFalse(FontFiles.isFont(0x3C68746D)) // "<htm"
        assertFalse(FontFiles.isFont(0))
    }

    @Test
    fun aFontThatIsWholeInMemoryIsToldTheSameWay() {
        // A font in a backup is; see Backup.kt.
        assertTrue(FontFiles.isFont(byteArrayOf(0, 1, 0, 0, 65)))
        assertTrue(FontFiles.isFont("OTTO".toByteArray()))
        assertFalse(FontFiles.isFont("<html>".toByteArray()))
        assertFalse(FontFiles.isFont(byteArrayOf(0, 1, 0))) // Cut short
        assertFalse(FontFiles.isFont(ByteArray(0)))
    }

    @Test
    fun aFontsIdIsTheHashOfWhatItHolds() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", FontFiles.idOf("abc".toByteArray()))
        assertEquals(FontFiles.ID_LENGTH, FontFiles.idOf(ByteArray(0)).length)
    }

    @Test
    fun aStoredFileIsNamedByItsIdAndTheNameItWasPickedUnder() {
        val name = FontFiles.fileName(id, "My Font.ttf")

        assertEquals(id, FontFiles.idOf(name))
        assertEquals("My Font.ttf", FontFiles.nameOf(name))

        // A name may hold the character that joins the two.
        val dashes = FontFiles.fileName(id, "a-b-c.otf")
        assertEquals(id, FontFiles.idOf(dashes))
        assertEquals("a-b-c.otf", FontFiles.nameOf(dashes))
    }

    @Test
    fun nothingElseIsAStoredFontFile() {
        assertNull(FontFiles.idOf(""))
        assertNull(FontFiles.idOf("My Font.ttf"))
        assertNull(FontFiles.idOf("g${id.drop(1)}-My Font.ttf")) // Not hex
        assertNull(FontFiles.idOf("${id.dropLast(1)}-My Font.ttf")) // One character short
        assertNull(FontFiles.idOf("${id}My Font.ttf")) // Nothing joins id and name
        assertNull(FontFiles.idOf("${id}.part")) // A copy that was cut short
        assertNull(FontFiles.idOf(".$id")) // A copy being made
    }

    @Test
    fun aNameCannotMakeAPathAndIsNotTooLong() {
        assertEquals("fonts_My Font.ttf", FontFiles.clean("fonts/My Font.ttf"))
        assertEquals("a_b", FontFiles.clean("a\u0000b"))
        assertEquals("font", FontFiles.clean("  "))
        assertEquals(FontFiles.NAME_LENGTH, FontFiles.clean("x".repeat(FontFiles.NAME_LENGTH + 10)).length)
    }
}
