package com.github.handewo.neon

import android.animation.ObjectAnimator
import android.text.TextUtils
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.TextView
import kotlin.math.ceil

/**
 * Scrolls a TextView's own text the way the display screen does: one line across the view, or
 * a block of text up through a window of visible lines, at the speed the display will use.
 * The editor's text box uses it as a live preview whenever it is not being edited in.
 *
 * It decides how many lines the view shows. While the preview is on, the view lays out all of
 * its text and, in vertical mode, is as tall as the window the display shows: [maxLines] lines,
 * but no taller than [maxHeight]. The text is moved by scrolling the view itself, so the view
 * stays where it is and only its content travels.
 * While the preview is off, the view shows its text the way an editor does: the beginning of
 * one line, or the end of as many lines as fit into that window.
 */
class TextScroller(private val view: TextView) {

    private var animation: ObjectAnimator? = null
    private var paused = false

    /** Whether the text is scrolling. Switched off while the view is being edited in. */
    var active: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            apply()
        }

    var speed: Long = 200
        set(value) {
            if (field == value) return
            field = value
            // The pass keeps its start and end, so the text keeps its position.
            start()
        }

    var vertical: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            apply()
        }

    /** The lines of the window the text scrolls through in vertical mode: the text's own lines. */
    var maxLines: Int = 1
        set(value) {
            if (field == value) return
            field = value
            // While the view is edited in, only the line limit follows. Its scroll must not
            // be touched, or the cursor would leave the screen.
            if (active) apply() else if (vertical) view.maxLines = linesThatFit()
        }

    /**
     * The most the window may be high, in pixels. The display's window is never taller than
     * its screen, so this is the screen's height.
     */
    var maxHeight: Int = view.resources.displayMetrics.heightPixels
        set(value) {
            if (field == value) return
            field = value
            apply()
        }

    private val layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        if (active) {
            // The text, its size or the view's own size changed, so the pass has new ends.
            if (vertical) correctHeightLater()
            start()
        }
    }

    private val attachListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            if (active) start()
        }

        override fun onViewDetachedFromWindow(v: View) {
            // The framework holds a running animator, which would keep this view alive.
            cancel()
        }
    }

    init {
        view.addOnLayoutChangeListener(layoutListener)
        view.addOnAttachStateChangeListener(attachListener)
    }

    /**
     * Lays the text out again. The owner calls it after changing the view's single-line mode,
     * which replaces the height limit set here.
     */
    fun refresh() {
        apply()
    }

    /** Stops scrolling while the screen is not visible. */
    fun pause() {
        paused = true
        animation?.pause()
    }

    fun resume() {
        paused = false
        animation?.resume()
    }

    /** To call when the view is gone for good. */
    fun close() {
        active = false
        view.removeOnLayoutChangeListener(layoutListener)
        view.removeOnAttachStateChangeListener(attachListener)
    }

    /** Gives the view the text layout its state calls for. */
    private fun apply() {
        if (active) {
            view.ellipsize = null
            view.maxLines = if (vertical) Int.MAX_VALUE else 1
            if (vertical) {
                view.setMinHeight(0)
                limitHeight()
            }
            start()
        } else {
            cancel()
            view.scrollTo(0, 0)
            view.setMinHeight(0)
            view.maxHeight = Int.MAX_VALUE
            view.maxLines = if (vertical) linesThatFit() else 1
            view.ellipsize = if (vertical) TextUtils.TruncateAt.START else TextUtils.TruncateAt.END
        }
    }

    /** Keeps the view as tall as the window, without cutting the text short. */
    private fun limitHeight() {
        val height = windowHeight()
        if (view.maxHeight != height) view.setMaxHeight(height)
    }

    /** The window's height, as on the display: [maxLines] lines, but no taller than [maxHeight]. */
    private fun windowHeight(): Int =
        DisplayMath.verticalViewportHeight(view.lineHeight.toFloat(), maxLines, maxHeight)

    /** The lines that fit into the window's height, and at least one. */
    private fun linesThatFit(): Int =
        (windowHeight() / view.lineHeight.coerceAtLeast(1)).coerceAtLeast(1)

    /**
     * A line's height is only final once the text has been laid out with its font. If it
     * turned out different, the limit is put right after the layout pass: a change made
     * during a layout pass does not reliably cause another one.
     */
    private fun correctHeightLater() {
        if (view.maxHeight == windowHeight()) return
        view.post {
            if (active && vertical) limitHeight()
        }
    }

    private fun cancel() {
        animation?.cancel()
        animation = null
    }

    /**
     * Starts or restarts the pass with the current settings. The text stays at the same point
     * of its pass, so a new speed takes effect where the text is instead of starting over.
     */
    private fun start() {
        if (!active || view.width == 0 || view.height == 0) return
        val layout = view.layout ?: return
        val position = animation?.takeIf { it.isRunning }?.animatedFraction ?: 0f
        cancel()

        // The view scrolls its own content the usual way: a scroll of -w puts the text entirely
        // before the view (to its right, or below it), +t entirely past it.
        if (vertical) {
            if (layout.height <= view.height) {
                view.scrollTo(0, 0)
                return
            }
            animation = ObjectAnimator.ofInt(view, "scrollY", -view.height, layout.height)
        } else {
            val textWidth = ceil(layout.getLineWidth(0)).toInt()
            if (textWidth <= view.width) {
                view.scrollTo(0, 0)
                return
            }
            animation = ObjectAnimator.ofInt(view, "scrollX", -view.width, textWidth)
        }
        val scroll = requireNotNull(animation)
        scroll.duration = DisplayMath.scrollDurationMs(speed)
        scroll.repeatCount = ObjectAnimator.INFINITE
        scroll.repeatMode = ObjectAnimator.RESTART
        scroll.interpolator = LinearInterpolator()
        scroll.start()
        scroll.setCurrentFraction(position)
        if (paused) scroll.pause()
    }
}
