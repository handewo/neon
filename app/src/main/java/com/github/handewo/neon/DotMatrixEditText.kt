package com.github.handewo.neon

import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.text.style.SuggestionSpan
import android.util.AttributeSet
import com.google.android.material.textfield.TextInputEditText

/**
 * The editor's text box. It is the [TextInputEditText] it was, and the frame around it puts its
 * outline on its background as before. Only its drawing differs: while a dot-matrix style is on
 * and nothing is being typed in the box, it shows its text as the dots of the screen
 * ([DotMatrixDrawing]). While the box has the focus it draws as an editor does, so that the cursor
 * is easy to place.
 */
class DotMatrixEditText(context: Context, attrs: AttributeSet?) : TextInputEditText(context, attrs) {

    /** Draws the text as dots while a dot-matrix style is on and the box has no focus. */
    val dots = DotMatrixDrawing(this) { canvas -> super.onDraw(canvas) }

    override fun onDraw(canvas: Canvas) {
        if (hasFocus() || !dots.draw(canvas)) super.onDraw(canvas)
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        if (!gainFocus) {
            // The keyboard underlines the words it suggests. Left in the text, they would show as a
            // row of dots under those words.
            val text = text
            if (text is android.text.Editable) {
                for (span in text.getSpans(0, text.length, SuggestionSpan::class.java)) text.removeSpan(span)
            }
        }
        // The box draws as dots or as text from now on.
        invalidate()
    }
}
