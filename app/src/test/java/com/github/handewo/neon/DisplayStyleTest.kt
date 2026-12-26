package com.github.handewo.neon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
        assertEquals(DisplayStyle.LED_MESSAGE_BOARD, DisplayStyle.fromId("led_message_board"))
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
    fun theRetroHandheldScreenIsGreenWithDarkDots() {
        val screen = requireNotNull(DisplayStyle.GAME_BOY_POCKET.screen)

        assertEquals(0xFFC4CFA1.toInt(), screen.background)
        assertEquals(0xFF1F1F1F.toInt(), screen.dots)
        // The lines between the dots are lighter than the screen, in every color.
        assertEquals(0xFFDDE3C9.toInt(), screen.gaps)
        val lines = requireNotNull(screen.gaps)
        for (shift in listOf(0, 8, 16)) {
            assertTrue("channel $shift", lines shr shift and 0xFF > screen.background shr shift and 0xFF)
        }
        // Its dots are squares, and they do not bloom.
        assertNull(screen.led)
        assertFalse(screen.glow)
    }

    @Test
    fun theLedMessageBoardLightsItsLedsInTheUsersFontColor() {
        val board = status.copy(style = "led_message_board")
        val screen = requireNotNull(DisplayStyle.LED_MESSAGE_BOARD.screen)

        // The face is the board's, and a lit LED has no color of the screen's own.
        assertNull(screen.dots)
        assertNull(screen.gaps)
        assertNotNull(screen.led)
        assertTrue(screen.glow)
        val look = board.look()
        assertEquals(status.fontColor, look.fontColor)
        assertEquals(screen.background, look.bgColor)
        assertEquals(0f, look.shadow, 0f)
        assertNull(look.font)
        assertFalse(look.bold)
        assertFalse(look.italic)
        // The screen the dots are drawn with is the board's, lit in the font color.
        assertEquals(screen.copy(dots = status.fontColor), look.screen)

        // Another font color lights the board otherwise, and nothing stored changes.
        val green = board.copy(fontColor = 0xFF67C23A.toInt()).look()
        assertEquals(0xFF67C23A.toInt(), green.fontColor)
        assertEquals(green.fontColor, green.screen?.dots)
        assertEquals(status.fontColor, board.fontColor)
        assertEquals(status.bgColor, board.bgColor)
        assertEquals(status.look(), board.copy(style = "plain").look())
    }

    @Test
    fun theLedMessageBoardFixesWhatTheRetroHandheldDoesButTheFontColor() {
        assertEquals(DisplayStyle.GAME_BOY_POCKET.fixes - EditorField.FONT_COLOR, DisplayStyle.LED_MESSAGE_BOARD.fixes)
        assertEquals(DisplayStyle.GAME_BOY_POCKET.fixes, DisplayStyle.GAME_BOY_POCKET.fixes)
    }

    @Test
    fun anEntryOfTheHistoryHasTheSameLook() {
        assertEquals(status.look(), status.toHistoryEntry().look())

        val pocket = status.copy(style = "game_boy_pocket")
        assertEquals(pocket.look(), pocket.toHistoryEntry().look())
        assertEquals("game_boy_pocket", pocket.toHistoryEntry().style)

        val board = status.copy(style = "led_message_board")
        assertEquals(board.look(), board.toHistoryEntry().look())
        assertEquals("led_message_board", board.toHistoryEntry().style)
    }
}
