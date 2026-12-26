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
    fun ledsAreRoundOnlyWhereTheyAreWideEnough() {
        val board = requireNotNull(DisplayStyle.LED_MESSAGE_BOARD.screen)
        val pocket = requireNotNull(DisplayStyle.GAME_BOY_POCKET.screen)
        // From 6 pixels on, a LED is drawn round; below that it is a square, as the rows of the
        // history have it, whose dots are 2 to 4 pixels wide.
        assertEquals(DotShape.ROUND, DotMath.shapeFor(board, 6))
        assertEquals(DotShape.ROUND, DotMath.shapeFor(board, 9))
        assertEquals(DotShape.ROUND, DotMath.shapeFor(board, 20))
        assertEquals(DotShape.SQUARE, DotMath.shapeFor(board, 5))
        assertEquals(DotShape.SQUARE, DotMath.shapeFor(board, 2))
        // The Retro handheld's dots are squares at every width.
        for (pitch in listOf(2, 5, 9, 20)) assertEquals(DotShape.SQUARE, DotMath.shapeFor(pocket, pitch))
    }

    @Test
    fun aRoundLedLeavesAFifthOfItsDotAroundIt() {
        // 9, 12, 16 and 20 pixels are the four sizes on a screen of 2 pixels to the dp.
        assertEquals(listOf(7, 10, 13, 16), listOf(9, 12, 16, 20).map { DotMath.ledDiameter(it) })
        // The least around a LED is 2 pixels, at the narrowest dots that are round.
        assertEquals(4, DotMath.ledDiameter(6))
        assertEquals(5, DotMath.ledDiameter(7))
        for (pitch in DotMath.LED_ROUND_FROM..40) {
            val led = DotMath.ledDiameter(pitch)
            assertTrue("$pitch leaves ${pitch - led}", pitch - led >= 2)
            assertTrue("$pitch gives $led", led < pitch)
        }
    }

    @Test
    fun theHaloOfLitLeds() {
        val strength = DotMath.HALO_STRENGTH
        fun one(x: Int, y: Int) = IntArray(9 * 7).also { it[y * 9 + x] = 1 }
        fun at(halo: FloatArray, x: Int, y: Int) = halo[y * 9 + x]

        // A single lit LED: it is fully lit, the dots beside it take a share of it and the ones at
        // its corners less, and every dot that is not next to it has nothing.
        val halo = DotMath.halo(one(4, 3), 9, 7)
        assertEquals(strength, at(halo, 4, 3), 1e-6f)
        for ((x, y) in listOf(3 to 3, 5 to 3, 4 to 2, 4 to 4)) assertEquals(0.35f * strength, at(halo, x, y), 1e-6f)
        for ((x, y) in listOf(3 to 2, 5 to 2, 3 to 4, 5 to 4)) assertEquals(0.12f * strength, at(halo, x, y), 1e-6f)
        for (x in 0 until 9) for (y in 0 until 7) {
            val nextToIt = Math.abs(x - 4) <= 1 && Math.abs(y - 3) <= 1
            if (!nextToIt) assertEquals("nothing at $x, $y", 0f, at(halo, x, y), 1e-6f)
        }

        // A line of lit LEDs: a dot beside it takes the light of three of them, the one next to it
        // and the two at its corners, and a dot beyond the end of the line only of the one there.
        val stem = IntArray(9 * 7).also { field -> for (y in 2..4) field[y * 9 + 4] = 1 }
        val beside = DotMath.halo(stem, 9, 7)
        assertEquals(strength, at(beside, 4, 3), 1e-6f)
        assertEquals((0.12f + 0.35f + 0.12f) * strength, at(beside, 3, 3), 1e-6f)
        assertEquals(0.35f * strength, at(beside, 4, 1), 1e-6f)
        assertEquals(0.12f * strength, at(beside, 3, 1), 1e-6f)
        assertEquals(0f, at(beside, 2, 3), 1e-6f)

        // Nothing lit, no halo. And the halo is never more than the strength, not even on a dot that
        // is off with every dot around it on.
        assertTrue(DotMath.halo(IntArray(9 * 7), 9, 7).all { it == 0f })
        val all = DotMath.halo(IntArray(9 * 7) { 1 }, 9, 7)
        assertTrue(all.all { it == strength })
        val hole = IntArray(9 * 7) { 1 }.also { it[3 * 9 + 4] = 0 }
        assertEquals(strength, DotMath.halo(hole, 9, 7)[3 * 9 + 4], 1e-6f)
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
