package com.github.handewo.neon

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import com.google.android.material.textview.MaterialTextView

/**
 * The text of the display. It is the [MaterialTextView] it was: it measures and lays out as that
 * does, and it is moved by the scroll the way that is. Only its drawing differs: while a dot-matrix
 * style is on, it draws its text as the dots of the screen instead ([DotMatrixDrawing]).
 */
class DotMatrixTextView(context: Context, attrs: AttributeSet?) : MaterialTextView(context, attrs) {

    /** Draws the text as dots while a dot-matrix style is on. */
    val dots = DotMatrixDrawing(this) { canvas -> super.onDraw(canvas) }

    override fun onDraw(canvas: Canvas) {
        if (!dots.draw(canvas)) super.onDraw(canvas)
    }
}
