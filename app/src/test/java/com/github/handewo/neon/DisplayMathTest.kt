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
    fun viewportIsAsTallAsTheText() {
        assertEquals(300, DisplayMath.verticalViewportHeight(300f, 1_000))
        assertEquals(100, DisplayMath.verticalViewportHeight(100f, 1_000))
        // A view is not laid out in fractions of a pixel.
        assertEquals(300, DisplayMath.verticalViewportHeight(300.9f, 1_000))
    }

    @Test
    fun viewportNeverExceedsAvailableHeight() {
        // More lines than fit on the screen: the viewport is the whole screen.
        assertEquals(1_000, DisplayMath.verticalViewportHeight(3_000f, 1_000))
    }

    @Test
    fun underForceScrollTheViewportIsTheWholeScreen() {
        // A text that would fit its own height crosses the screen instead, bottom edge to top.
        assertEquals(1_000, DisplayMath.verticalViewportHeight(300f, 1_000, forceScroll = true))
        assertEquals(1_000, DisplayMath.verticalViewportHeight(3_000f, 1_000, forceScroll = true))
        assertEquals(0, DisplayMath.verticalViewportHeight(300f, 0, forceScroll = true))
    }

    @Test
    fun viewportHandlesDegenerateInputs() {
        assertEquals(0, DisplayMath.verticalViewportHeight(300f, 0))
        assertEquals(0, DisplayMath.verticalViewportHeight(300f, -10))
        assertEquals(1, DisplayMath.verticalViewportHeight(0f, 1_000))
        assertEquals(1, DisplayMath.verticalViewportHeight(-10f, 1_000))
    }

    @Test
    fun textWalksWhereItDoesNotFitAndEverywhereWhenForced() {
        // Text that fits stands still.
        assertFalse(DisplayMath.scrolls(doesNotFit = false, forceScroll = false))
        assertTrue(DisplayMath.scrolls(doesNotFit = true, forceScroll = false))
        assertTrue(DisplayMath.scrolls(doesNotFit = false, forceScroll = true))
        assertTrue(DisplayMath.scrolls(doesNotFit = true, forceScroll = true))
    }

    @Test
    fun underReverseAPassRunsTheOtherWay() {
        // A line comes in from the right and goes out at the left; a vertical text comes up from the bottom.
        assertEquals(1_000f to (-200f), DisplayMath.passEnds(1_000f, -200f, reverse = false))
        // Reverse direction swaps the two ends of the pass.
        assertEquals((-200f) to 1_000f, DisplayMath.passEnds(1_000f, -200f, reverse = true))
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
