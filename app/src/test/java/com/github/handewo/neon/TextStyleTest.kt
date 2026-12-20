package com.github.handewo.neon

import android.graphics.Typeface
import org.junit.Assert.assertEquals
import org.junit.Test

class TextStyleTest {

    @Test
    fun neitherIsTheNormalStyle() {
        assertEquals(Typeface.NORMAL, textStyle(bold = false, italic = false))
    }

    @Test
    fun boldAndItalicAreWhatTypefaceNames() {
        assertEquals(Typeface.BOLD, textStyle(bold = true, italic = false))
        assertEquals(Typeface.ITALIC, textStyle(bold = false, italic = true))
    }

    @Test
    fun bothAtOnceIsBoth() {
        assertEquals(Typeface.BOLD_ITALIC, textStyle(bold = true, italic = true))
    }
}
