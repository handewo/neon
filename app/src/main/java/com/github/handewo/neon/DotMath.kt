package com.github.handewo.neon

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** The arithmetic of a dot-matrix screen. It is pure, so that it is unit-tested on the host. */
object DotMath {

    /**
     * How wide a dot is at each size there is to choose, in dp, the smallest dots first: about 80
     * of the smallest across a phone 360 dp wide. The first three grow by about a third each.
     *
     * How large they can be is set by the text. A dot is lit when the text covers half of it, and
     * the stems of a letter are about a ninth of its height: a stem that lies across two dots
     * lights neither, and the letter falls apart. So 8 dp still carries the default 100 sp, whose
     * stems are about 9 dp. The owner asked for 10 dp too (2026-12-25), which wants a text of
     * about 120 sp or more.
     *
     * A size in dp, and not a number of dots across the window: that is the same however the phone
     * is held, and a system bar takes nothing from it. The first version counted the dots across
     * the width of the window, and on a phone turned they were twice as wide.
     */
    private val DOT_DP = floatArrayOf(4.5f, 6f, 8f, 10f)

    /** No dot is narrower than this, whatever the screen. */
    private const val MIN_PITCH = 2

    /** The sizes of dot there are to choose from, from [SMALLEST] to [LEVELS]: one for each of [DOT_DP]. */
    const val LEVELS = 4
    const val SMALLEST = 1

    /**
     * How many dots a line of text needs at least to be read, when it is shown as dots. A row of
     * the history has a text small beside the dots of the screen, and takes smaller ones for it.
     *
     * Ten were not enough: on a phone the owner could not tell what text an entry of the Pocket
     * had. At eighteen the small letters are seven or eight dots high, and can be told apart. More
     * makes the dots so fine that the strokes grow thin.
     */
    const val DOTS_PER_LINE = 18

    /**
     * The width of one dot, in whole pixels, at the size [level] of the dot on a screen of
     * [density] pixels to the dp. Whole pixels, so that every dot on a screen is as wide as every
     * other. A width exactly between two pixels gets the larger.
     */
    fun pitch(density: Float, level: Int = SMALLEST): Int {
        val dp = DOT_DP[(level - 1).coerceIn(0, DOT_DP.lastIndex)]
        return max(MIN_PITCH, floor(dp * density + 0.5f).toInt())
    }

    /**
     * The dots to show a text in that is [textHeight] pixels high on a screen whose dots are
     * [pitch] pixels wide: those, unless they are so coarse that fewer than [DOTS_PER_LINE] of them
     * cover the height of the text, which cannot be read then. Such a text is shown in dots as wide
     * as leave it [DOTS_PER_LINE] over its height.
     */
    fun pitchForText(textHeight: Int, pitch: Int): Int =
        min(pitch, max(MIN_PITCH, textHeight / DOTS_PER_LINE))

    /**
     * How far a picture that lies at [position] pixels has to move, in pixels, to sit on whole dots:
     * never more than half a [pitch] either way. The picture a view shows is taken once. While the
     * view slides, the picture is moved by this, so that the dots stay where the screen has them
     * and the picture steps from one dot to the next, as it does on a real screen.
     *
     * The nearest dot it is, and a position exactly between two dots goes on to the next one, from
     * either side. It is not [round]: that sends a half to the even number, which here would depend
     * on where on the screen the picture happens to be.
     */
    fun snap(position: Float, pitch: Int): Float = floor(position / pitch + 0.5f) * pitch - position

    /**
     * The dots it takes to cover [size] pixels: one before them and one after, for where the picture
     * is moved by half a dot.
     */
    fun cells(size: Int, pitch: Int): Int = ceil(size.toDouble() / pitch).toInt() + 2

    /**
     * The dots of a picture that lie whole inside a view. In the picture's own measure the dot
     * [i] covers the pixels `[i * pitch - pitch, i * pitch)`, and the view is the pixels
     * `[from, to)` of it. A dot is shown whole or not at all, as on a real screen, so the dots
     * that the view's edge cuts through are not among them.
     */
    fun dotsInside(from: Float, to: Float, pitch: Int): IntRange =
        ceil(from / pitch + 1f - NEARLY).toInt()..floor(to / pitch + NEARLY).toInt()

    /** What is nearer to a whole number than this is taken for one. */
    private const val NEARLY = 0.0001f
}
