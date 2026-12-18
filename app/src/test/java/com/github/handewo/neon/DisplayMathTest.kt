package com.github.handewo.neon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayMathTest {

    @Test
    fun durationIsInvertedAndHasExpectedValues() {
        assertEquals(20_400L, DisplayMath.scrollDurationMs(5))
        assertEquals(18_450L, DisplayMath.scrollDurationMs(200))
        assertEquals(450L, DisplayMath.scrollDurationMs(2_000))
    }

    @Test
    fun durationIsClampedToSafeRange() {
        assertEquals(100L, DisplayMath.scrollDurationMs(2_045))
        assertEquals(100L, DisplayMath.scrollDurationMs(9_000))
        assertEquals(60_000L, DisplayMath.scrollDurationMs(-10_000))
    }

    @Test
    fun viewportIsAsHighAsTheLinesOfTheText() {
        assertEquals(300, DisplayMath.verticalViewportHeight(100f, 3, 1_000))
        assertEquals(100, DisplayMath.verticalViewportHeight(100f, 1, 1_000))
        assertEquals(
            400,
            DisplayMath.verticalViewportHeight(100f, DisplayMath.lineCount("one\ntwo\nthree\nfour"), 1_000)
        )
    }

    @Test
    fun aTextHasOneMoreLineThanLineBreaks() {
        assertEquals(1, DisplayMath.lineCount(""))
        assertEquals(1, DisplayMath.lineCount("Hello world"))
        assertEquals(2, DisplayMath.lineCount("one\ntwo"))
        assertEquals(4, DisplayMath.lineCount("one\ntwo\nthree\nfour"))
    }

    @Test
    fun anEmptyLineIsALineAndOtherBreaksCountToo() {
        assertEquals(3, DisplayMath.lineCount("one\n\nthree"))
        assertEquals(3, DisplayMath.lineCount("\n\n"))
        assertEquals(2, DisplayMath.lineCount("one\n"))
        assertEquals(2, DisplayMath.lineCount("one\r\ntwo"))
        assertEquals(2, DisplayMath.lineCount("第一行\n第二行"))
    }

    @Test
    fun viewportNeverExceedsAvailableHeight() {
        assertEquals(1_000, DisplayMath.verticalViewportHeight(100f, 30, 1_000))
    }

    @Test
    fun viewportHandlesDegenerateInputs() {
        assertEquals(0, DisplayMath.verticalViewportHeight(100f, 3, 0))
        assertEquals(0, DisplayMath.verticalViewportHeight(100f, 3, -10))
        assertEquals(1, DisplayMath.verticalViewportHeight(0f, 3, 1_000))
        assertEquals(100, DisplayMath.verticalViewportHeight(100f, 0, 1_000))
    }

    @Test
    fun scrollDecisionsUseTheAvailableSpace() {
        assertTrue(DisplayMath.needsVerticalScroll(1_200f, 1_000))
        assertFalse(DisplayMath.needsVerticalScroll(1_000f, 1_000))
        assertTrue(DisplayMath.needsHorizontalScroll(1_200f, 1_000))
        assertFalse(DisplayMath.needsHorizontalScroll(1_000f, 1_000))
    }

    @Test
    fun verticalOffsetsAreSymmetric() {
        val start = DisplayMath.verticalStartOffset(400, 1_200f)
        val end = DisplayMath.verticalEndOffset(400, 1_200f)
        assertEquals(800f, start, 0.001f)
        assertEquals(-800f, end, 0.001f)
    }
}
