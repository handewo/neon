package com.github.handewo.neon

import android.graphics.Typeface

/**
 * The style of the text: bold, italic or both, as [Typeface] has it, for the typeface of
 * whatever font draws the text. Pure, so that it can be unit-tested.
 */
fun textStyle(bold: Boolean, italic: Boolean): Int =
    (if (bold) Typeface.BOLD else Typeface.NORMAL) or (if (italic) Typeface.ITALIC else Typeface.NORMAL)
