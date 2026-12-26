package com.github.handewo.neon

import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnLayout

class DisplayActivity : AppCompatActivity() {
    private lateinit var contentRoot: FrameLayout
    private lateinit var displayView: DisplayView
    private lateinit var displayText: DotMatrixTextView
    private lateinit var displayConstraint: ConstraintLayout
    private lateinit var neonText: String

    private var speed = 200L
    private var verticalMode = false
    /** Whether the text walks even where it would fit, as the editor's "Force scroll" asks. */
    private var forceScroll = false
    /** Whether the text walks the other way: in from the left, or down from the top. */
    private var reverse = false
    private var animationStarted = false
    /** The infinite scroll animation. It never ends on its own, so the activity stops it. */
    private var scrollAnimation: ObjectAnimator? = null
    /**
     * Whether a tap stopped the text. It then stays where it is until the next tap, leaving the
     * display and coming back included.
     */
    private var stoppedByTap = false
    /** The width of a dot while a dot-matrix style is on, and 0 while the text is drawn plain. */
    private var dotPitch = 0

    @SuppressLint("SourceLockedOrientationActivity")
    private fun setOrientation(o: Int) {
        when (o) {
            1 -> requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            2 -> requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            3 -> requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
            4 -> requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_display)

        contentRoot = window.decorView.findViewById(android.R.id.content)
        displayView = findViewById(R.id.display_view)
        displayText = findViewById(R.id.display_text)
        displayConstraint = findViewById(R.id.display_constraint)

        // A tap anywhere on the display stops the walking text, and the next tap lets it walk on
        // (issue #7). A swipe is not a tap: the view tells them apart.
        displayView.setOnClickListener { onDisplayTap() }

        val cutoutMode = intent.getBooleanExtra("CUTOUT", false)
        neonText = intent.getStringExtra("NEON_TEXT") ?: getString(R.string.default_text)
        val fontSize = intent.getIntExtra("FONT_SIZE", Defaults.FONT_SIZE).coerceAtLeast(1)
        val fontColor = intent.getIntExtra("FONT_COLOR", Defaults.FONT_COLOR)
        val bgColor = intent.getIntExtra("BG_COLOR", Defaults.BG_COLOR)
        speed = intent.getLongExtra("SPEED", Defaults.SPEED)
        val shadow = intent.getFloatExtra("SHADOW", Defaults.SHADOW).coerceAtLeast(0f)
        val orientation = intent.getIntExtra("ORIENTATION", 0)
        verticalMode = intent.getBooleanExtra("VERTICAL_MODE", false)
        forceScroll = intent.getBooleanExtra("FORCE_SCROLL", false)
        reverse = intent.getBooleanExtra("REVERSE", false)
        val font = intent.getStringExtra("FONT_ID")
        val bold = intent.getBooleanExtra("BOLD", false)
        val italic = intent.getBooleanExtra("ITALIC", false)
        // The size of the dots, where the style has any: one of the sizes there are to choose from.
        val pixelSize = intent.getIntExtra("PIXEL_SIZE", DotMath.SMALLEST).coerceIn(DotMath.SMALLEST, DotMath.LEVELS)
        // What the text is drawn with: the settings above, or what the style fixes in their place.
        val look = DisplayStyle.fromId(intent.getStringExtra("STYLE")).lookOf(fontColor, bgColor, shadow, font, bold, italic)
        if (!verticalMode) {
            // One scrolling line cannot show line breaks.
            neonText = neonText.replace('\n', ' ')
        }

        setOrientation(orientation)

        window.attributes.layoutInDisplayCutoutMode =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }

        val screen = look.screen
        if (screen == null) {
            contentRoot.setBackgroundColor(look.bgColor)
        } else {
            // The dots belong to the screen and stay where they are while the text moves over them.
            // So the content root wears the grid, and the text view only puts its dots on it.
            dotPitch = DotMath.pitch(resources.displayMetrics.density, pixelSize)
            contentRoot.background = DotGridDrawable(screen, dotPitch)
            displayText.dots.screen = screen
            displayText.dots.pitch = dotPitch
            displayText.dots.gridOwner = contentRoot
        }
        // The font and its style have to be set before the text is laid out, which measures
        // its width.
        displayText.setTypeface(FontStore(this).typeface(look.font) ?: Typeface.DEFAULT, textStyle(look.bold, look.italic))
        displayText.text = neonText
        displayText.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSize.toFloat())
        displayText.setTextColor(look.fontColor)
        displayText.setShadowLayer(look.shadow, 0f, 0f, look.fontColor)

        if (verticalMode) {
            displayText.maxLines = Int.MAX_VALUE
            displayText.ellipsize = null
            displayText.setHorizontallyScrolling(false)
        } else {
            displayText.maxLines = 1
            displayText.ellipsize = null
            displayText.setHorizontallyScrolling(true)
        }
        if (dotPitch > 0) {
            // A dot is drawn whole or not at all (DotMatrixDrawing), and a view is drawn nowhere
            // but inside its box. So the box is a dot wider than the text on every side that is
            // not an edge of the screen, or the dots at the ends of the text would be lost. The
            // scroll starts and ends a dot further out for it in the horizontal mode, and the
            // view is that much taller in the vertical mode, where the text keeps its place.
            // Where the lit dots bloom it is two dots, so that the halo is not cut off at the ends
            // of the text.
            val margin = if (screen?.glow == true) 2 * dotPitch else dotPitch
            if (verticalMode) displayText.setPadding(0, margin, 0, margin)
            else displayText.setPadding(margin, margin, margin, margin)
        }

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).let { controller ->
            controller.hide(
                WindowInsetsCompat.Type.statusBars() or
                    WindowInsetsCompat.Type.navigationBars() or
                    WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.captionBar() or
                    WindowInsetsCompat.Type.mandatorySystemGestures() or
                    WindowInsetsCompat.Type.systemGestures() or
                    WindowInsetsCompat.Type.tappableElement()
            )
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        ViewCompat.setOnApplyWindowInsetsListener(contentRoot) { view, insets ->
            val cutout = insets.displayCutout
            if (!cutoutMode && cutout != null) {
                view.setPadding(
                    cutout.safeInsetLeft,
                    cutout.safeInsetTop,
                    cutout.safeInsetRight,
                    cutout.safeInsetBottom
                )
            } else if (cutoutMode) {
                view.setPadding(0, 0, 0, 0)
            }
            // Wait for layout after padding is applied so sizing uses the visible area.
            view.doOnLayout { startScrolling() }
            insets
        }

        // Fallback: insets are normally dispatched before the first layout, but if
        // they are not, still start scrolling so the text is never left static.
        // animationStarted guards against a double start.
        contentRoot.doOnLayout { startScrolling() }
    }

    override fun onStart() {
        super.onStart()
        // A tap may have stopped the text on purpose. Coming back to the display does not undo that.
        if (!stoppedByTap) scrollAnimation?.resume()
    }

    override fun onStop() {
        // The animation is infinite. Without this it would keep ticking while the display
        // is in the background.
        scrollAnimation?.pause()
        super.onStop()
    }

    override fun onDestroy() {
        // A running animator is held by the framework, which would keep this activity and
        // its views alive for the life of the process.
        scrollAnimation?.cancel()
        scrollAnimation = null
        super.onDestroy()
    }

    /** A tap on the display stops the walking text; the next tap lets it walk on from where it stopped. */
    private fun onDisplayTap() {
        val animation = scrollAnimation ?: return
        stoppedByTap = !stoppedByTap
        // Vertical mode starts its animation a layout pass later. A tap before that is remembered
        // by `stoppedByTap` and honored when the animation starts.
        if (animation.isStarted) {
            if (stoppedByTap) animation.pause() else animation.resume()
        }
    }

    private fun startScrolling() {
        if (animationStarted) return

        val availableWidth =
            contentRoot.width - contentRoot.paddingLeft - contentRoot.paddingRight
        val availableHeight =
            contentRoot.height - contentRoot.paddingTop - contentRoot.paddingBottom
        if (availableWidth <= 0 || availableHeight <= 0) return

        val textWidth = displayText.paint.measureText(neonText)
        // The lines are as wide as the screen in the vertical mode, and in the horizontal mode the
        // one line is as wide as it wants to be.
        val textHeight = measureTextHeight(
            if (verticalMode) View.MeasureSpec.makeMeasureSpec(availableWidth, View.MeasureSpec.EXACTLY)
            else View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        // What the view is made high: the text and its padding.
        val viewHeight = textHeight.toInt() + displayText.paddingTop + displayText.paddingBottom

        val animation = if (verticalMode) {
            // The band is as tall as the text, where a line that wraps counts for every line
            // it takes, and never taller than the screen. Under Force scroll it is the whole
            // screen, so that the text walks from the bottom edge to the top edge.
            val viewportHeight =
                DisplayMath.verticalViewportHeight(textHeight, availableHeight, forceScroll)

            // Only the visible lines are seen: the constraint layout is the band they scroll
            // through, cut to that height and centered on the screen.
            (displayConstraint.layoutParams as FrameLayout.LayoutParams).apply {
                width = ViewGroup.LayoutParams.MATCH_PARENT
                height = viewportHeight
                gravity = Gravity.CENTER_VERTICAL
            }
            displayConstraint.requestLayout()

            displayText.layoutParams.width = availableWidth
            displayText.layoutParams.height = viewHeight
            // A constraint layout honors a new size only for a child that asks to be laid out.
            // Without this the text view stays as high as the band, and only its first lines are
            // ever drawn.
            displayText.requestLayout()

            // The text walks where it does not fit its band, because more lines than fit on
            // the screen, and everywhere when it is made to.
            val doesNotFit = DisplayMath.needsVerticalScroll(textHeight, viewportHeight)
            if (!DisplayMath.scrolls(doesNotFit, forceScroll)) {
                animationStarted = true
                return
            }

            // From below the band to above it, or the other way under Reverse direction.
            val (from, to) = DisplayMath.passEnds(
                DisplayMath.verticalStartOffset(viewportHeight, textHeight),
                DisplayMath.verticalEndOffset(viewportHeight, textHeight),
                reverse
            )
            ObjectAnimator.ofFloat(displayText, "translationY", from, to)
        } else {
            // A line taller than the screen, as a large font makes with the phone turned, is centered
            // on the screen like any other. Its view is `wrap_content`, which is never taller than
            // its parent, and a TextView draws its first line from its top however high the view is.
            // So the view was cut to the height of the screen, the top of the screen stayed blank
            // and the bottom of the letters was cut off (found by the owner on 2026-12-25).
            if (viewHeight > availableHeight) {
                displayText.layoutParams.height = viewHeight
                displayText.requestLayout()
            }
            val doesNotFit = DisplayMath.needsHorizontalScroll(textWidth, availableWidth)
            if (!DisplayMath.scrolls(doesNotFit, forceScroll)) {
                animationStarted = true
                return
            }
            // The band is only as wide as the line, and a view is drawn nowhere but inside its
            // parent. A line shorter than the screen, which walks only under Force scroll, would
            // leave its band at once and be seen in nothing but a strip at the left edge. So the
            // line's view, and with it the band, is at least as wide as the screen.
            displayText.minWidth = availableWidth
            displayText.requestLayout()
            val inset = displayText.paddingLeft.toFloat()
            // From the right edge of the screen to the left, or the other way under Reverse direction.
            val (from, to) = DisplayMath.passEnds(availableWidth.toFloat() - inset, -textWidth - inset, reverse)
            ObjectAnimator.ofFloat(displayText, "translationX", from, to)
        }

        animation.duration = DisplayMath.scrollDurationMs(speed)
        animation.repeatCount = ObjectAnimator.INFINITE
        animation.repeatMode = ObjectAnimator.RESTART
        animation.interpolator = LinearInterpolator()
        scrollAnimation = animation
        animationStarted = true
        if (dotPitch > 0) {
            // The dots step from one to the next, and which dot shows what is worked out when the
            // text view draws. A view that slides is not drawn again by a hardware renderer unless
            // it is invalidated: its translation only moves what it drew the last time, by pixels
            // and off the grid. So every step of the animation has the view drawn again.
            animation.addUpdateListener { displayText.invalidate() }
        }

        if (verticalMode) {
            // Start after the band has been laid out at its new height.
            displayConstraint.doOnLayout { startAnimation(animation) }
        } else {
            startAnimation(animation)
        }
    }

    /** Starts the scroll animation, and stops it at once if a tap stopped the text before it existed. */
    private fun startAnimation(animation: ObjectAnimator) {
        animation.start()
        if (stoppedByTap) animation.pause()
    }

    /**
     * How high the text is on the lines [widthSpec] names, without its padding: what the view will
     * need for it. The view itself is asked, by having it measure its text on such lines. So the
     * height has the view's own line breaking, and the taller lines it gives to characters the
     * phone's own font lacks, the Chinese ones, which come from a fallback font.
     *
     * A `StaticLayout` built here without those came out shorter, the view was made that short,
     * and the bottom of the last line was never drawn: by a tenth of the text's size for one line
     * in Chinese, and by nothing in English (found by the owner on 2026-12-25).
     */
    private fun measureTextHeight(widthSpec: Int): Float {
        displayText.measure(
            widthSpec,
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        return (displayText.measuredHeight - displayText.paddingTop - displayText.paddingBottom).toFloat()
    }
}
