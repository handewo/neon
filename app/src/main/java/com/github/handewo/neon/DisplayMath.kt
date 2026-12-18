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
     * The lines of a text: one more than its line breaks, so that a text without
     * any has one line, and an empty line is a line too.
     *
     * This is how many lines the vertical viewport shows at once. A line that
     * wraps on the screen still counts as one, so a wrapped text is taller than
     * its viewport and scrolls through it.
     */
    fun lineCount(text: CharSequence): Int = text.count { it == '\n' } + 1

    /**
     * Height of the vertical scrolling viewport, in pixels.
     *
     * [lines] is the number of lines visible at once. The viewport never
     * exceeds the available screen height.
     */
    fun verticalViewportHeight(
        lineHeight: Float,
        lines: Int,
        availableHeight: Int
    ): Int {
        if (availableHeight <= 0) return 0
        return (lineHeight * lines.coerceAtLeast(1)).toInt().coerceIn(1, availableHeight)
    }

    fun needsVerticalScroll(textHeight: Float, viewportHeight: Int): Boolean =
        textHeight > viewportHeight

    fun needsHorizontalScroll(textWidth: Float, availableWidth: Int): Boolean =
        textWidth > availableWidth

    /**
     * Text is vertically centered inside the viewport, so these offsets move
     * it from fully below the viewport to fully above it.
     */
    fun verticalStartOffset(viewportHeight: Int, textHeight: Float): Float =
        (viewportHeight + textHeight) / 2f

    fun verticalEndOffset(viewportHeight: Int, textHeight: Float): Float =
        -verticalStartOffset(viewportHeight, textHeight)
}
