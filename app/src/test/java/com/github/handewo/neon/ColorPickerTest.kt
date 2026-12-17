package com.github.handewo.neon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class ColorPickerTest {

    /** The colors the editor's picker offered before the picker was rewritten, in the order it listed them. */
    private val colorsBefore = listOf(
        "#ffffff", "#f6e58d", "#FFE7BA", "#ff7979", "#badc58", "#dff9fb",
        "#4CAF50", "#2196F3", "#F44336", "#FF9800", "#FFBB86", "#9E9E9E",
        "#67C23A", "#E6A23C", "#F56C6C", "#A020F0", "#409EFF", "#FFC1C1",
        "#7ed6df", "#e056fd", "#686de0", "#30336b", "#95afc0", "#008B8B",
        "#000000"
    )

    /** A color's red, green and blue, each from 0 to 1. */
    private fun channels(color: Int): List<Double> = listOf(
        (color shr 16 and 0xFF) / 255.0,
        (color shr 8 and 0xFF) / 255.0,
        (color and 0xFF) / 255.0
    )

    /** Hue of a color as an angle: red at 0, green at 120, blue at 240. Not for a gray. */
    private fun hue(color: Int): Double {
        val (r, g, b) = channels(color)
        val spread = maxOf(r, g, b) - minOf(r, g, b)
        return 60 * when (maxOf(r, g, b)) {
            r -> ((g - b) / spread + 6) % 6
            g -> (b - r) / spread + 2
            else -> (r - g) / spread + 4
        }
    }

    /** How far a color is from a gray of the same brightness: 0 for a gray, 1 for a pure color. */
    private fun saturation(color: Int): Double {
        val (r, g, b) = channels(color)
        val top = maxOf(r, g, b)
        return if (top == 0.0) 0.0 else (top - minOf(r, g, b)) / top
    }

    /** WCAG's contrast ratio between two opaque colors: 1 for none, 21 for black on white. */
    private fun contrast(a: Int, b: Int): Double {
        val la = SwatchColors.luminance(a) + 0.05
        val lb = SwatchColors.luminance(b) + 0.05
        return max(la, lb) / min(la, lb)
    }

    @Test
    fun thePickerOffersTheColorsItOfferedBefore() {
        assertEquals(
            colorsBefore.map { it.lowercase() }.sorted(),
            PICKER_COLORS.map { SwatchColors.codeOf(it).lowercase() }.sorted()
        )
    }

    @Test
    fun andNoneOfThemTwice() {
        assertEquals(PICKER_COLORS.size, PICKER_COLORS.toSet().size)
    }

    @Test
    fun orderedWithAScaleFromWhiteToBlackOnTop() {
        assertEquals(
            listOf("#FFFFFF", "#DFF9FB", "#95AFC0", "#9E9E9E", "#000000"),
            PICKER_COLORS.take(5).map { SwatchColors.codeOf(it) }
        )
        assertTrue(PICKER_COLORS.take(5).all { saturation(it) < 0.25 })
        assertTrue("whole rows", PICKER_COLORS.size % 5 == 0)
    }

    @Test
    fun theColorFamiliesAcrossFromRedToPurpleInEveryRowBelowIt() {
        for (row in 1..4) {
            val hues = PICKER_COLORS.subList(row * 5, row * 5 + 5).map { hue(it) }
            for (i in 1 until hues.size) assertTrue("row $row: $hues", hues[i] > hues[i - 1])
        }
    }

    @Test
    fun andBelowItEachColumnRunningFromLightToDark() {
        for (column in 0 until 5) for (row in 1 until 4) {
            val above = PICKER_COLORS[row * 5 + column]
            val below = PICKER_COLORS[(row + 1) * 5 + column]
            assertTrue(
                "column $column: ${SwatchColors.codeOf(above)} over ${SwatchColors.codeOf(below)}",
                SwatchColors.luminance(above) > SwatchColors.luminance(below)
            )
        }
    }

    @Test
    fun luminanceIsTheOneWCAGDefines() {
        assertEquals(0.0, SwatchColors.luminance(SwatchColors.BLACK), 0.0)
        assertEquals(1.0, SwatchColors.luminance(SwatchColors.WHITE), 0.0)
        assertEquals(0.2126, SwatchColors.luminance(0xFFFF0000.toInt()), 0.0001)
        assertEquals(0.7152, SwatchColors.luminance(0xFF00FF00.toInt()), 0.0001)
        assertEquals(0.0722, SwatchColors.luminance(0xFF0000FF.toInt()), 0.0001)
        assertEquals(0.2158, SwatchColors.luminance(0xFF808080.toInt()), 0.0001)
    }

    @Test
    fun aLightSwatchGetsABlackTickAndADarkOneAWhiteTick() {
        assertEquals(SwatchColors.BLACK, SwatchColors.markColor(SwatchColors.WHITE))
        assertEquals(SwatchColors.WHITE, SwatchColors.markColor(SwatchColors.BLACK))
        assertEquals(SwatchColors.BLACK, SwatchColors.markColor(0xFFFF7979.toInt()))
        assertEquals(SwatchColors.WHITE, SwatchColors.markColor(0xFF30336B.toInt()))
    }

    @Test
    fun andAlwaysTheOneThatContrastsMoreWithTheSwatch() {
        for (color in PICKER_COLORS) {
            val mark = SwatchColors.markColor(color)
            val other = if (mark == SwatchColors.BLACK) SwatchColors.WHITE else SwatchColors.BLACK
            val ofMark = contrast(color, mark)
            assertTrue("color $color: $ofMark against ${contrast(color, other)}", ofMark >= contrast(color, other))
            assertTrue("color $color: contrast $ofMark", ofMark >= 3.0)
        }
    }

    @Test
    fun theNearlyWhiteAndNearlyBlackSwatchesGetAnOutline() {
        assertEquals(
            listOf(0xFFFFFFFF.toInt(), 0xFFDFF9FB.toInt(), SwatchColors.BLACK),
            PICKER_COLORS.filter { SwatchColors.needsOutline(it) }
        )
    }

    @Test
    fun andNoOtherSwatchDoes() {
        assertFalse(SwatchColors.needsOutline(0xFFF6E58D.toInt()))
        assertFalse(SwatchColors.needsOutline(0xFFFFE7BA.toInt()))
        assertFalse(SwatchColors.needsOutline(0xFF30336B.toInt()))
    }

    @Test
    fun aColorCodeNamesAColor() {
        val color = 0xFF33FF22.toInt()
        assertEquals(color, SwatchColors.parse("#33FF22"))
        assertEquals(color, SwatchColors.parse("33FF22"))
        assertEquals(color, SwatchColors.parse("#33ff22"))
        assertEquals(color, SwatchColors.parse("  #3F2 "))
        assertEquals(SwatchColors.BLACK, SwatchColors.parse("#000"))
        assertEquals(SwatchColors.WHITE, SwatchColors.parse("FFFFFF"))
    }

    @Test
    fun andAnyOtherTextNamesNone() {
        for (text in listOf("", "  ", "#", "#33FF2", "#33FF223", "33FF2G", "#33 FF22", "#-33FF22", "##33FF22", "0x33FF22", "rgb(51,255,34)")) {
            assertNull("\"$text\"", SwatchColors.parse(text))
        }
    }

    @Test
    fun aColorIsShownAsTheCodeThatNamesIt() {
        assertEquals("#33FF22", SwatchColors.codeOf(0xFF33FF22.toInt()))
        assertEquals("#000000", SwatchColors.codeOf(SwatchColors.BLACK))
        for (color in PICKER_COLORS) assertEquals(color, SwatchColors.parse(SwatchColors.codeOf(color)))
    }
}
