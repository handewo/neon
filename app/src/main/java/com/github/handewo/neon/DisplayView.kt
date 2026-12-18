package com.github.handewo.neon

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.hypot

/**
 * The root of the display: the whole screen, through which the walking text is seen.
 *
 * It differs from a plain [FrameLayout] in three ways:
 * - It measures its content the way a horizontal scroll view does, as wide as the text wants to be,
 *   so that none of a long line is cut off before it walks into view.
 * - It has no scrolling of its own. Its scroll offset stays zero, so a swipe cannot move the text
 *   (issue #7); only the animation in [DisplayActivity] does.
 * - It reports a click for a tap, not for a swipe. A plain view reports one whenever the finger goes
 *   up on the view it went down on, however far it traveled in between.
 */
class DisplayView(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var isATap = false

    /**
     * Watches every gesture, so that a swipe never becomes a click: once the finger has traveled
     * further than the touch slop, the gesture ends as canceled as far as the view itself is
     * concerned.
     */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (!isClickable) return super.dispatchTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                isATap = true
            }
            // A second finger makes the gesture something other than a tap.
            MotionEvent.ACTION_POINTER_DOWN -> isATap = false
            MotionEvent.ACTION_MOVE ->
                if (isATap && hypot(event.x - downX, event.y - downY) > touchSlop) isATap = false
            MotionEvent.ACTION_UP ->
                if (!isATap) {
                    val cancel = MotionEvent.obtain(event)
                    cancel.action = MotionEvent.ACTION_CANCEL
                    try {
                        return super.dispatchTouchEvent(cancel)
                    } finally {
                        cancel.recycle()
                    }
                }
        }
        return super.dispatchTouchEvent(event)
    }

    override fun measureChildWithMargins(
        child: View,
        parentWidthMeasureSpec: Int,
        widthUsed: Int,
        parentHeightMeasureSpec: Int,
        heightUsed: Int
    ) {
        val lp = child.layoutParams as MarginLayoutParams
        val childWidthMeasureSpec = if (lp.width == LayoutParams.MATCH_PARENT) {
            // Vertical mode: the text wraps, so its container is as wide as the display.
            val widthSize = (MeasureSpec.getSize(parentWidthMeasureSpec) -
                paddingLeft - paddingRight - lp.leftMargin - lp.rightMargin + widthUsed)
                .coerceAtLeast(0)
            MeasureSpec.makeMeasureSpec(widthSize, MeasureSpec.EXACTLY)
        } else {
            // Horizontal mode: as wide as the line is, however long.
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        }
        val childHeightMeasureSpec = getChildMeasureSpec(
            parentHeightMeasureSpec,
            paddingTop + paddingBottom + lp.topMargin + lp.bottomMargin + heightUsed,
            lp.height
        )
        child.measure(childWidthMeasureSpec, childHeightMeasureSpec)
    }
}
