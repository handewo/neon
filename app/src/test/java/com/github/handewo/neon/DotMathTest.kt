package com.github.handewo.neon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DotMathTest {

    @Test
    fun thePitchIsWholePixelsAndAboutSixteenDotsAcrossEveryHundred() {
        // A 1080-pixel screen has 6.75 pixels to a dot: 7.
        assertEquals(7, DotMath.pitch(1080))
        assertEquals(5, DotMath.pitch(720))
        assertEquals(9, DotMath.pitch(1440))
        assertEquals(4, DotMath.pitch(560))
        assertEquals(2, DotMath.pitch(300))
    }

    @Test
    fun aScreenIsNeverDividedByLessThanTwoPixels() {
        assertEquals(2, DotMath.pitch(0))
        assertEquals(2, DotMath.pitch(1))
        assertEquals(2, DotMath.pitch(319))
    }

    @Test
    fun everyScreenHasAboutSixteenDotsAcrossEveryHundredPixels() {
        for (width in listOf(320, 480, 720, 1080, 1440, 2160, 3040)) {
            val dots = width.toFloat() / DotMath.pitch(width)
            assertTrue("$width pixels give $dots dots", dots in 140f..160f)
        }
    }

    @Test
    fun aPictureMovesToTheNearestWholeDot() {
        val pitch = 7
        assertEquals(0f, DotMath.snap(0f, pitch), 1e-4f)
        assertEquals(0f, DotMath.snap(21f, pitch), 1e-4f)
        // 3.4 is nearer to 0 than to 7: the picture goes back by 3.4.
        assertEquals(-3.4f, DotMath.snap(3.4f, pitch), 1e-4f)
        // 3.5 is exactly between 0 and 7: the picture goes on to 7, by 3.5.
        assertEquals(3.5f, DotMath.snap(3.5f, pitch), 1e-4f)
        assertEquals(0.6f, DotMath.snap(6.4f, pitch), 1e-4f)
        assertEquals(3.4f, DotMath.snap(-3.4f, pitch), 1e-4f)
        // -3.5 is exactly between -7 and 0, and -10.5 between -14 and -7: each goes on to the next
        // one, by 3.5. So a picture exactly between two dots always moves on, never back.
        assertEquals(3.5f, DotMath.snap(-3.5f, pitch), 1e-4f)
        assertEquals(3.5f, DotMath.snap(-10.5f, pitch), 1e-4f)
        // A hair before the half goes back.
        assertEquals(-3.4f, DotMath.snap(-3.6f, pitch), 1e-4f)
        assertEquals(0f, DotMath.snap(-14f, pitch), 1e-4f)
    }

    @Test
    fun theMoveIsNeverMoreThanHalfADotAndLandsOnADot() {
        for (pitch in listOf(2, 3, 5, 7, 9)) {
            for (step in 0 until 1000) {
                val position = (step - 500) * pitch / 137f
                val move = DotMath.snap(position, pitch)
                assertTrue("$position by $move at pitch $pitch", abs(move) <= pitch / 2f + 1e-3f)
                val moved = position + move
                assertEquals("$position lands on $moved", 0f, moved % pitch, 1e-3f)
            }
        }
    }

    @Test
    fun theDotsCoverTheViewAndHalfADotMore() {
        assertEquals(12, DotMath.cells(70, 7))
        assertEquals(13, DotMath.cells(71, 7))
        assertEquals(3, DotMath.cells(1, 7))

        // The dots start one before the view. Where the picture is moved back by half a dot, the
        // last of them still has to reach the view's far edge.
        for (pitch in listOf(2, 3, 5, 7, 9)) {
            for (size in 1..2000 step 7) {
                val cells = DotMath.cells(size, pitch)
                assertTrue("$size pixels at pitch $pitch take $cells dots", (cells - 1) * pitch - pitch / 2 >= size)
            }
        }
    }

    @Test
    fun onlyTheDotsAViewShowsWholeAreDrawn() {
        // The dot `i` covers the pixels `[i * pitch - pitch, i * pitch)`, so the first whole one
        // of a view that starts at 0 is dot 1.
        assertEquals(1..144, DotMath.dotsInside(0f, 720f, 5))
        // The picture moved on by half a dot: the view is the pixels from -2.5 to 717.5.
        assertEquals(1..143, DotMath.dotsInside(-2.5f, 717.5f, 5))
        // And moved back by half a dot.
        assertEquals(2..144, DotMath.dotsInside(2.5f, 722.5f, 5))
        // A view less than a dot wide shows none whole.
        assertTrue(DotMath.dotsInside(0f, 3f, 5).isEmpty())
        assertTrue(DotMath.dotsInside(2.4f, 2.6f, 5).isEmpty())
        // A hair off a whole number is not taken for the edge of a dot.
        assertEquals(1..2, DotMath.dotsInside(-0.00001f, 10.00001f, 5))
    }

    @Test
    fun everyDotInsideLiesWholeInAViewAndNoOtherDoes() {
        // A hair: nearer than this to the edge of the view, an edge of a dot is taken for the
        // view's own, so that a rounding of the arithmetic does not take a whole dot for a cut one.
        val hair = 0.01f
        for (pitch in listOf(2, 3, 5, 7, 9)) {
            for (step in 0 until 600) {
                val from = (step % 60 - 30) * 0.37f
                val to = from + (step / 60 + 1) * pitch * 0.9f
                val dots = DotMath.dotsInside(from, to, pitch)
                for (i in -4..60) {
                    val before = i * pitch - pitch - from
                    val after = to - i * pitch
                    val place = "dot $i of the view from $from to $to at pitch $pitch"
                    if (before >= hair && after >= hair) assertTrue("$place lies whole in the view", i in dots)
                    if (before <= -hair || after <= -hair) assertFalse("$place is cut by the view's edge", i in dots)
                }
            }
        }
    }
}
