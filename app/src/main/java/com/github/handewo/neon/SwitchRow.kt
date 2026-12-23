package com.github.handewo.neon

import android.content.Context
import android.util.AttributeSet
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.LinearLayout

/**
 * A row of the editor page that holds a label and, at the right, a switch: the label is its first
 * child and the switch its second.
 *
 * The switch takes what the label leaves of the row, so that it can be tapped in the empty space
 * to the left of where it is drawn. That went wrong from font scale 2.0 on: the longest label took
 * the whole row and wrapped, and the switch was left with no width to draw in.
 *
 * So the switch is measured once without limits before the row measures itself. Where the row's
 * own pass leaves it narrower than that, the label is given the rest of the row beside a switch of
 * its own width: it wraps onto another line if its text is too long for that, and the row grows
 * with it, as its height wraps its content. Where the label fits, the row measures as a
 * LinearLayout does.
 */
class SwitchRow(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (childCount != 2 || MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        val label = getChildAt(0)
        val switch = getChildAt(1)
        val unlimited = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        switch.measure(unlimited, unlimited)
        val wanted = switch.measuredWidth
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        if (switch.measuredWidth >= wanted) return
        // The label takes only what is left of the row beside a switch of its own width. The
        // parameters are changed in place and the row measures itself again at once, so nothing
        // has to ask for a layout.
        (label.layoutParams as LayoutParams).apply {
            width = 0
            weight = 1f
        }
        (switch.layoutParams as LayoutParams).width = ViewGroup.LayoutParams.WRAP_CONTENT
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
