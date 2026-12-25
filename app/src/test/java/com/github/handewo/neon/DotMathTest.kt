package com.github.handewo.neon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DotMathTest {

    @Test
    fun thePitchIsWholePixelsOfTheDotSizesInDp() {
        // 4.5, 6 and 8 dp, on screens of 3, 2.75 and 2 pixels to the dp. A width exactly between
        // two pixels gets the larger: 6 dp at 2.75 is 16.5 pixels, and 17.
        assertEquals(14, DotMath.pitch(3f))
        assertEquals(18, DotMath.pitch(3f, 2))
        assertEquals(24, DotMath.pitch(3f, 3))
        // 4.5, 6, 8 and 10 dp: 12, 16.5, 22 and 27.5 pixels, the halves to the larger.
        assertEquals(listOf(12, 17, 22, 28), (1..4).map { DotMath.pitch(2.75f, it) })
        assertEquals(listOf(9, 12, 16, 20), (1..4).map { DotMath.pitch(2f, it) })
    }

    @Test
    fun aboutEightyOfTheSmallestDotsGoAcrossAPhone360DpWide() {
        // However the phone is held, and whatever a system bar takes from the window: the dot is
        // 4.5 dp, which changes with neither.
        assertEquals(82, 990 / DotMath.pitch(2.75f))
        assertEquals(77, 1080 / DotMath.pitch(3f))
    }

    @Test
    fun eachSizeAfterTheFirstHasWiderDots() {
        for (density in listOf(1.5f, 2f, 2.625f, 2.75f, 3f, 3.5f, 4f)) {
            for (level in 1 until DotMath.LEVELS) {
                assertTrue(
                    "at $density pixels to the dp: the dots of level ${level + 1} are wider than those of $level",
                    DotMath.pitch(density, level + 1) > DotMath.pitch(density, level)
                )
            }
            assertEquals("the smallest is the size by default", DotMath.pitch(density), DotMath.pitch(density, DotMath.SMALLEST))
            assertEquals("a size there is not is the smallest", DotMath.pitch(density), DotMath.pitch(density, 0))
            assertEquals("or the largest", DotMath.pitch(density, DotMath.LEVELS), DotMath.pitch(density, 99))
        }
        // There is a size for every level, and no more: the last is 10 dp.
        assertEquals(30, DotMath.pitch(3f, DotMath.LEVELS))
    }

    @Test
    fun aDotIsNeverNarrowerThanTwoPixels() {
        assertEquals(2, DotMath.pitch(0f))
        assertEquals(2, DotMath.pitch(0.3f))
        assertEquals(2, DotMath.pitch(0.3f, 3))
    }

    @Test
    fun aSmallTextIsShownInDotsItCanBeReadIn() {
        // The screen's dots where they leave a line of the text eighteen of them high.
        assertEquals(4, DotMath.pitchForText(textHeight = 77, pitch = 4))
        assertEquals(3, DotMath.pitchForText(textHeight = 56, pitch = 3))
        // Coarser ones than that cannot show the text: the line gets smaller dots.
        assertEquals(4, DotMath.pitchForText(textHeight = 77, pitch = 14))
        assertEquals(3, DotMath.pitchForText(textHeight = 56, pitch = 9))
        assertEquals(2, DotMath.pitchForText(textHeight = 30, pitch = 9))
        // Never narrower than two pixels, whatever the text.
        assertEquals(2, DotMath.pitchForText(textHeight = 5, pitch = 14))
    }

    @Test
    fun aLineOfTheHistoryTextHasEnoughDotsToBeRead() {
        // A line of 24 sp text is 56 to 84 pixels on the phones there are, and has sixteen dots to
        // it at the least, where the dots are rounded to whole pixels.
        for (lineHeight in 56..84) {
            val pitch = DotMath.pitchForText(lineHeight, 99)
            assertTrue("$lineHeight px give $pitch px dots, ${lineHeight / pitch} to a line", lineHeight / pitch >= 16)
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
