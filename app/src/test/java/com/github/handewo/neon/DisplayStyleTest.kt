package com.github.handewo.neon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayStyleTest {

    private val status = EditorStatus(
        id = 1,
        text = "Hello",
        fontSize = 100,
        fontColor = 0xFFF56C6C.toInt(),
        speed = 200L,
        bgColor = 0xFF686DE0.toInt(),
        cutout = true,
        shadow = 17f,
        orientation = 0,
        verticalMode = false,
        font = "a-font",
        bold = true,
        italic = true
    )

    @Test
    fun anIdNamesItsStyleAndAnythingElseIsPlain() {
        assertEquals(DisplayStyle.PLAIN, DisplayStyle.fromId("plain"))
        assertEquals(DisplayStyle.GAME_BOY_POCKET, DisplayStyle.fromId("game_boy_pocket"))
        assertEquals(DisplayStyle.PLAIN, DisplayStyle.fromId(null))
        assertEquals(DisplayStyle.PLAIN, DisplayStyle.fromId(""))
        // A style a newer version wrote is no crash: it reads as Plain.
        assertEquals(DisplayStyle.PLAIN, DisplayStyle.fromId("retro"))
        // Every id is a word, and no two are the same.
        val ids = DisplayStyle.entries.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        ids.forEach { assertTrue(it, it.matches(Regex("[a-z0-9_]+"))) }
    }

    @Test
    fun plainIsTheUsersOwnSettingsAndFixesNothing() {
        assertEquals("plain", status.style)
        assertEquals(DisplayStyle.PLAIN, DisplayStyle.fromId(status.style))

        val look = status.look()
        assertEquals(status.fontColor, look.fontColor)
        assertEquals(status.bgColor, look.bgColor)
        assertEquals(status.shadow, look.shadow, 0f)
        assertEquals(status.font, look.font)
        assertEquals(status.bold, look.bold)
        assertEquals(status.italic, look.italic)
        assertFalse(look.dotMatrix)
        assertNull(look.screen)
        assertTrue(DisplayStyle.PLAIN.fixes.isEmpty())
    }

    @Test
    fun aScreenFixesTheLookAndLeavesTheUsersOwnSettingsStored() {
        val pocket = status.copy(style = "game_boy_pocket")
        val screen = requireNotNull(DisplayStyle.GAME_BOY_POCKET.screen)

        val look = pocket.look()
        assertEquals(screen.dots, look.fontColor)
        assertEquals(screen.background, look.bgColor)
        assertEquals(0f, look.shadow, 0f)
        assertFalse(look.bold)
        assertFalse(look.italic)
        assertNull(look.font)
        assertTrue(look.dotMatrix)
        assertEquals(screen, look.screen)
    }

    @Test
    fun whatAScreenFixesIsWhatTheEditorHasToHide() {
        assertEquals(
            setOf(
                EditorField.FONT_COLOR,
                EditorField.BG_COLOR,
                EditorField.SHADOW,
                EditorField.FONT,
                EditorField.BOLD,
                EditorField.ITALIC
            ),
            DisplayStyle.GAME_BOY_POCKET.fixes
        )
        // The size and the motion stay the user's, as the owner asked.
        listOf(EditorField.FONT_SIZE, EditorField.SPEED, EditorField.VERTICAL_MODE, EditorField.FORCE_SCROLL, EditorField.REVERSE, EditorField.ORIENTATION, EditorField.CUTOUT)
            .forEach { assertFalse("$it is fixed", it in DisplayStyle.GAME_BOY_POCKET.fixes) }
    }

    @Test
    fun theUsersOwnSettingsComeBackWithPlain() {
        val pocket = status.copy(style = "game_boy_pocket")

        // Nothing of the user's settings changed while the style was on.
        assertEquals(17f, pocket.shadow, 0f)
        assertEquals("a-font", pocket.font)
        assertTrue(pocket.bold)
        assertTrue(pocket.italic)
        assertEquals(status.fontColor, pocket.fontColor)
        assertEquals(status.bgColor, pocket.bgColor)
        assertEquals(status.look(), pocket.copy(style = "plain").look())
    }

    @Test
    fun thePocketScreenIsGreenWithDarkDots() {
        val screen = requireNotNull(DisplayStyle.GAME_BOY_POCKET.screen)

        assertEquals(0xFFC4CFA1.toInt(), screen.background)
        assertEquals(0xFF1F1F1F.toInt(), screen.dots)
        // The lines between the dots are lighter than the screen, in every color.
        assertEquals(0xFFDDE3C9.toInt(), screen.gaps)
        for (shift in listOf(0, 8, 16)) {
            assertTrue("channel $shift", screen.gaps shr shift and 0xFF > screen.background shr shift and 0xFF)
        }
    }

    @Test
    fun anEntryOfTheHistoryHasTheSameLook() {
        assertEquals(status.look(), status.toHistoryEntry().look())

        val pocket = status.copy(style = "game_boy_pocket")
        assertEquals(pocket.look(), pocket.toHistoryEntry().look())
        assertEquals("game_boy_pocket", pocket.toHistoryEntry().style)
    }
}
