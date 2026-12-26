package com.github.handewo.neon

import androidx.annotation.StringRes

/**
 * The screen of a dot-matrix style: what its dots are drawn with, whatever the user's own colors are.
 *
 * @property background the face of the screen, between the dots
 * @property dots a dot that is on, or null where the user's font color lights it
 * @property gaps the thin lines between square dots, over the whole screen and over lit dots alike.
 * A shade lighter than the screen is what parts the dots without darkening the screen. Null where
 * the screen has none.
 * @property led a round LED that is off, where the screen has such LEDs. Null where the dots are squares.
 * @property glow whether lit dots have a halo, as LEDs that bloom do
 */
data class DotScreen(
    val background: Int,
    val dots: Int?,
    val gaps: Int? = null,
    val led: Int? = null,
    val glow: Boolean = false
)

/**
 * What the text is drawn with: the user's settings, or what a style puts in the place of those it
 * fixes. The display, the editor's box and the history all draw from it.
 */
data class Look(
    val fontColor: Int,
    val bgColor: Int,
    val shadow: Float,
    val bold: Boolean,
    val italic: Boolean,
    val font: String?,
    /** The dot-matrix screen of the style, or null where the text is drawn as it is. */
    val screen: DotScreen?
) {
    /** Whether the text is drawn as dots. */
    val dotMatrix: Boolean get() = screen != null
}

/**
 * A look the text can be shown in. [PLAIN] is the user's own: every color, the glow, the font and
 * its style are the settings'. Another style has a screen of its own and fixes those settings, all
 * but the font color where the screen's LEDs are lit in it.
 *
 * The id is the word the database, the Intent and a backup hold. It is kept as a string there, so
 * that a style a newer version wrote is read as [PLAIN] here and never crashes.
 */
enum class DisplayStyle(val id: String, @StringRes val nameRes: Int, val screen: DotScreen?) {

    /** The user's own colors on their own background, with their own glow, font and style. */
    PLAIN("plain", R.string.style_plain, null),

    /**
     * A dot-matrix screen like those of the handheld consoles of 1996: dark dots on a pale green
     * screen. The look is the screen's; the size of the text is the user's.
     *
     * It is shown as Retro handheld, a name of the app's own. Its id is the one it was first stored
     * by, the name of the console it imitates, so that what a phone stored before still names it.
     */
    GAME_BOY_POCKET(
        "game_boy_pocket",
        R.string.style_retro_handheld,
        DotScreen(background = 0xFFC4CFA1.toInt(), dots = 0xFF1F1F1F.toInt(), gaps = 0xFFDDE3C9.toInt())
    ),

    /**
     * An LED message board, as the panels above a shop are: round LEDs on a black face, dim where
     * they are off. The face is the board's; a lit LED is the user's font color, and it blooms.
     */
    LED_MESSAGE_BOARD(
        "led_message_board",
        R.string.style_led_message_board,
        DotScreen(background = 0xFF0A0C0F.toInt(), dots = null, gaps = null, led = 0xFF3C4249.toInt(), glow = true)
    );

    /**
     * The settings this style fixes: none where the text is the user's own, and all the screen
     * decides, but the font color where the screen leaves the color of its lit dots to the user.
     */
    val fixes: Set<EditorField>
        get() = when {
            screen == null -> emptySet()
            screen.dots == null -> FIXED - EditorField.FONT_COLOR
            else -> FIXED
        }

    /**
     * What the text is drawn with in this style. The user's own settings stay stored as they are,
     * and are back when Plain is chosen again. Where a screen's dots are lit in the user's font
     * color, the screen of the look says so: its dots have that color.
     */
    fun lookOf(fontColor: Int, bgColor: Int, shadow: Float, font: String?, bold: Boolean, italic: Boolean): Look {
        val screen = screen ?: return Look(fontColor, bgColor, shadow, bold, italic, font, null)
        val lit = screen.dots ?: fontColor
        return Look(lit, screen.background, 0f, false, false, null, screen.copy(dots = lit))
    }

    companion object {
        /** What a screen decides: the colors, the glow, the font and its style. */
        private val FIXED = setOf(
            EditorField.FONT_COLOR,
            EditorField.BG_COLOR,
            EditorField.SHADOW,
            EditorField.FONT,
            EditorField.BOLD,
            EditorField.ITALIC
        )

        /** The style an id names, and Plain for none or for one that this version does not know. */
        fun fromId(id: String?): DisplayStyle = DisplayStyle.entries.firstOrNull { it.id == id } ?: PLAIN
    }
}

/** What the editor's configuration is drawn with, on the display and in the text box. */
fun EditorStatus.look(): Look =
    DisplayStyle.fromId(style).lookOf(fontColor, bgColor, shadow, font, bold, italic)

/** What an entry of the history is drawn with. */
fun HistoryEntry.look(): Look =
    DisplayStyle.fromId(style).lookOf(fontColor, bgColor, shadow, font, bold, italic)
