package com.github.handewo.neon

/**
 * Pure display math shared by [DisplayActivity].
 *
 * Keeping this logic outside the activity makes it unit-testable without an
 * Android device.
 */
object DisplayMath {
    private const val BASE_DURATION_MS = 20_450L
    private const val MS_PER_SPEED_UNIT = 10L
    private const val MIN_DURATION_MS = 100L
    private const val MAX_DURATION_MS = 60_000L

    /**
     * Converts the editor speed value (higher = faster) into an animation
     * duration in milliseconds.
     */
    fun scrollDurationMs(speed: Long): Long =
        (BASE_DURATION_MS - speed * MS_PER_SPEED_UNIT)
            .coerceIn(MIN_DURATION_MS, MAX_DURATION_MS)

    /**
     * Height of the vertical scrolling viewport, in pixels: as tall as the text,
     * [textHeight], where a line that wraps counts for every line it takes, but
     * never taller than the available screen height.
     *
     * Under [forceScroll] the viewport is the whole screen instead, so that a text
     * that would fit walks from the bottom edge of the screen to its top edge.
     * Only the display asks for that: the editor's preview keeps a box as tall as
     * the text, whatever Force scroll says.
     */
    fun verticalViewportHeight(
        textHeight: Float,
        availableHeight: Int,
        forceScroll: Boolean = false
    ): Int {
        if (availableHeight <= 0) return 0
        if (forceScroll) return availableHeight
        return textHeight.toInt().coerceIn(1, availableHeight)
    }

    fun needsVerticalScroll(textHeight: Float, viewportHeight: Int): Boolean =
        textHeight > viewportHeight

    fun needsHorizontalScroll(textWidth: Float, availableWidth: Int): Boolean =
        textWidth > availableWidth

    /**
     * Whether the text walks. It has to where it does not fit; [forceScroll] makes
     * it walk where it would fit too.
     */
    fun scrolls(doesNotFit: Boolean, forceScroll: Boolean): Boolean = doesNotFit || forceScroll

    /**
     * Text is vertically centered inside the viewport, so these offsets move
     * it from fully below the viewport to fully above it.
     */
    fun verticalStartOffset(viewportHeight: Int, textHeight: Float): Float =
        (viewportHeight + textHeight) / 2f

    fun verticalEndOffset(viewportHeight: Int, textHeight: Float): Float =
        -verticalStartOffset(viewportHeight, textHeight)

    /**
     * Where a pass begins and where it ends: the text comes from [start] and goes to [end].
     * Under [reverse] it walks the other way, a line in from the left instead of the right,
     * and a vertical text down from the top instead of up from the bottom.
     */
    fun passEnds(start: Float, end: Float, reverse: Boolean): Pair<Float, Float> =
        if (reverse) end to start else start to end
}
