package com.github.handewo.neon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryEntryTest {

    private val entry = HistoryEntry(
        id = 7,
        text = "Hello",
        fontSize = 60,
        fontColor = 1,
        speed = 200L,
        bgColor = 2,
        cutout = true,
        shadow = 30f,
        orientation = 1,
        verticalMode = false,
        shownAt = 1_000L
    )

    @Test
    fun anEntryShowsTheSameAsAnExactCopy() {
        assertTrue(entry.showsTheSameAs(entry.copy()))

        // When it was shown, and with what id, makes no difference.
        assertTrue(entry.showsTheSameAs(entry.copy(id = 99, shownAt = 5_000L)))
    }

    @Test
    fun anyOtherTextOrStyleIsNotTheSame() {
        val others = listOf(
            entry.copy(text = "Other"),
            entry.copy(fontSize = 61),
            entry.copy(fontColor = 9),
            entry.copy(speed = 201L),
            entry.copy(bgColor = 9),
            entry.copy(cutout = false),
            entry.copy(shadow = 31f),
            entry.copy(orientation = 2),
            entry.copy(verticalMode = true),
            entry.copy(forceScroll = true),
            entry.copy(reverse = true),
            entry.copy(font = "a-font"),
            entry.copy(bold = true),
            entry.copy(italic = true),
            entry.copy(style = "game_boy_pocket"),
            entry.copy(pixelSize = 2)
        )
        // One different value per setting of the display, the font, its style and the look included.
        assertEquals(16, others.size)
        others.forEach { other ->
            assertFalse("differing in ${other}", entry.showsTheSameAs(other))
            assertFalse(other.showsTheSameAs(entry))
        }
    }

    @Test
    fun theGoneMaxLineSettingMakesNoDifference() {
        // Entries shown with different "Max line number" values look the same now.
        // The setting is gone: the number of lines comes from the text.
        assertTrue(entry.copy(maxLine = 1).showsTheSameAs(entry.copy(maxLine = 30)))
    }

    @Test
    fun anEntryAndTheEditorStatusCarryTheSameConfiguration() {
        val status = entry.toStatus()

        // The editor keeps one row, and it is the one with id 1.
        assertEquals(1, status.id)
        assertEquals(entry.text, status.text)
        assertEquals(entry.fontSize, status.fontSize)
        assertEquals(entry.fontColor, status.fontColor)
        assertEquals(entry.speed, status.speed)
        assertEquals(entry.bgColor, status.bgColor)
        assertEquals(entry.cutout, status.cutout)
        assertEquals(entry.shadow, status.shadow, 0f)
        assertEquals(entry.orientation, status.orientation)
        assertEquals(entry.verticalMode, status.verticalMode)
        assertEquals(entry.forceScroll, status.forceScroll)
        assertEquals(entry.reverse, status.reverse)
        assertEquals(entry.font, status.font)
        assertEquals(entry.bold, status.bold)
        assertEquals(entry.italic, status.italic)
        assertEquals(entry.style, status.style)
        assertEquals(entry.pixelSize, status.pixelSize)
        assertTrue(entry.showsTheSameAs(status.toHistoryEntry()))
    }

    @Test
    fun aStyleTravelsWithTheConfiguration() {
        val retro = entry.copy(style = "game_boy_pocket")

        assertEquals("game_boy_pocket", retro.toStatus().style)
        assertEquals("game_boy_pocket", retro.toStatus().toHistoryEntry().style)
        assertFalse(retro.showsTheSameAs(entry.copy(style = "plain")))
    }

    @Test
    fun theFontTravelsWithTheConfiguration() {
        val withFont = entry.copy(font = "a-font")

        assertEquals("a-font", withFont.toStatus().font)
        assertEquals("a-font", withFont.toStatus().toHistoryEntry().font)
        assertEquals(null, entry.toStatus().font)
    }

    @Test
    fun theStyleTravelsWithTheConfiguration() {
        val styled = entry.copy(bold = true, italic = true)

        assertEquals(true, styled.toStatus().bold)
        assertEquals(true, styled.toStatus().italic)
        assertTrue(styled.showsTheSameAs(styled.toStatus().toHistoryEntry()))
        assertEquals(false, entry.toStatus().bold)
        assertEquals(false, entry.toStatus().italic)
    }

    @Test
    fun savingAnEntryDoesNotMakeItAnother() {
        // What the user saved is not part of what the entry shows, so a saved entry is still the same one.
        assertTrue(entry.showsTheSameAs(entry.copy(saved = true)))

        // A configuration does not say whether it is saved: that is the entry's alone.
        assertEquals(false, entry.copy(saved = true).toStatus().toHistoryEntry().saved)
    }
}
