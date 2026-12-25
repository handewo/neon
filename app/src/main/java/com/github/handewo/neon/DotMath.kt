package com.github.handewo.neon

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/** The arithmetic of a dot-matrix screen. It is pure, so that it is unit-tested on the host. */
object DotMath {

    /** How many dots a screen has across, as the Game Boy Pocket's screen has. */
    const val DOTS_ACROSS = 160

    /**
     * The width of one dot, in whole pixels: about [DOTS_ACROSS] dots across [widthPx]. Whole
     * pixels, so that every dot on a screen is as wide as every other. A width exactly between two
     * pitches gets the larger.
     */
    fun pitch(widthPx: Int): Int = max(2, (widthPx / DOTS_ACROSS.toFloat() + 0.5f).toInt())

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
