package com.github.handewo.neon

import android.animation.ObjectAnimator
import android.text.TextUtils
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.TextView
import kotlin.math.ceil

/**
 * Scrolls a TextView's own text the way the display screen does: one line across the view, or
 * a block of text up through a window as tall as the text, at the speed the display will
 * use. The editor's text box uses it as its live preview, while the editor's "Live preview"
 * switch is on and the box is not being edited in.
 *
 * Like on the display, the text walks only where it does not fit, unless [forceScroll] is on,
 * and under [reverse] it walks the other way: in from the left, or down from the top.
 * While the preview runs, the view lays out all of its text and, in vertical mode, is as tall
 * as the text, at most [maxHeight], under [forceScroll] too: the display's whole-screen band
 * under Force scroll is the display's own, and the preview does not copy it. The text is moved
 * by scrolling the view itself, so the view stays where it is and only its content travels.
 * Whenever the preview does not run, the view shows its text the way an editor does: the
 * beginning of one line, or the end of as many lines as fit into [maxHeight]. As a plain
 * editor ([plainEditor]) it shows all of its text, wrapped, as tall as that needs, at most
 * [maxHeight].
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

    /** Whether the text walks even where it would fit the view, as the display's "Force scroll" asks. */
    var forceScroll: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            // The box keeps its size; only the walking changes.
            start()
        }

    /** Whether the text walks the other way, as the display's "Reverse direction" asks. */
    var reverse: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            // The pass keeps its ends, the other way round, so the text stays where it is.
            start(mirrored = true)
        }

    /**
     * Whether the view is an ordinary editor while the scroll is off, as the editor's box is
     * with Live preview off. Its text then wraps and may take as many lines as fit into
     * [maxHeight], whatever the mode. With the preview on, the box shows one line in
     * horizontal mode while it is edited in, and the end of its lines in vertical mode.
     */
    var plainEditor: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            apply()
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
            if (vertical) limitHeight()
            start()
        } else {
            cancel()
            view.scrollTo(0, 0)
            view.setMinHeight(0)
            view.maxHeight = Int.MAX_VALUE
            view.maxLines = if (plainEditor || vertical) linesThatFit() else 1
            view.ellipsize = when {
                plainEditor -> null
                vertical -> TextUtils.TruncateAt.START
                else -> TextUtils.TruncateAt.END
            }
        }
    }

    /** Keeps the view as tall as the window, without cutting the text short. */
    private fun limitHeight() {
        val height = windowHeight()
        if (view.maxHeight != height) view.setMaxHeight(height)
    }

    /**
     * The window's height: as tall as the text, a line that wraps counting for every line it
     * takes, but no taller than [maxHeight]. It does not change under [forceScroll]: on the
     * display the band is the whole screen then, which the preview does not copy. Until the text
     * is laid out only [maxHeight] is known, and that is the most the view may be high anyway.
     */
    private fun windowHeight(): Int =
        DisplayMath.verticalViewportHeight((view.layout?.height ?: maxHeight).toFloat(), maxHeight)

    /** The lines that fit into [maxHeight], and at least one. */
    private fun linesThatFit(): Int =
        (maxHeight / view.lineHeight.coerceAtLeast(1)).coerceAtLeast(1)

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
     * of its pass, so a new speed takes effect where the text is instead of starting over. Where
     * the pass now runs the other way ([mirrored]), the same point is as far from its other end.
     */
    private fun start(mirrored: Boolean = false) {
        if (!active || view.width == 0 || view.height == 0) return
        val layout = view.layout ?: return
        val running = animation?.takeIf { it.isRunning }
        val position = running?.animatedFraction ?: 0f
        cancel()

        // The view scrolls its own content the usual way: a scroll of -w puts the text entirely
        // before the view (to its right, or below it), +t entirely past it. Under [reverse] the
        // pass runs from the one to the other the other way round.
        // Where the text fits the view it stands still, unless it is made to walk.
        if (vertical) {
            if (!DisplayMath.scrolls(layout.height > view.height, forceScroll)) {
                view.scrollTo(0, 0)
                return
            }
            val (from, to) = DisplayMath.passEnds(-view.height.toFloat(), layout.height.toFloat(), reverse)
            animation = ObjectAnimator.ofInt(view, "scrollY", from.toInt(), to.toInt())
        } else {
            val textWidth = ceil(layout.getLineWidth(0)).toInt()
            if (!DisplayMath.scrolls(textWidth > view.width, forceScroll)) {
                view.scrollTo(0, 0)
                return
            }
            val (from, to) = DisplayMath.passEnds(-view.width.toFloat(), textWidth.toFloat(), reverse)
            animation = ObjectAnimator.ofInt(view, "scrollX", from.toInt(), to.toInt())
        }
        val scroll = requireNotNull(animation)
        scroll.duration = DisplayMath.scrollDurationMs(speed)
        scroll.repeatCount = ObjectAnimator.INFINITE
        scroll.repeatMode = ObjectAnimator.RESTART
        scroll.interpolator = LinearInterpolator()
        scroll.start()
        scroll.setCurrentFraction(if (mirrored && running != null) 1f - position else position)
        if (paused) scroll.pause()
    }
}
