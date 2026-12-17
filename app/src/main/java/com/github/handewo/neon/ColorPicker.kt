package com.github.handewo.neon

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.text.Editable
import android.text.TextWatcher
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import androidx.annotation.ColorInt
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The colors the picker offers, in the order they are shown, one line to a row of the grid: a scale from
 * white to black on top, then the color families across (red, orange and yellow, green, blue, purple) with
 * their shades from light to dark downwards, so that below the scale each row is one depth of shade and
 * each column one color.
 */
val PICKER_COLORS: List<Int> = listOf(
    0xFFFFFFFF.toInt(), 0xFFDFF9FB.toInt(), 0xFF95AFC0.toInt(), 0xFF9E9E9E.toInt(), 0xFF000000.toInt(),
    0xFFFFC1C1.toInt(), 0xFFFFE7BA.toInt(), 0xFFF6E58D.toInt(), 0xFF7ED6DF.toInt(), 0xFFE056FD.toInt(),
    0xFFFF7979.toInt(), 0xFFFFBB86.toInt(), 0xFFBADC58.toInt(), 0xFF409EFF.toInt(), 0xFF686DE0.toInt(),
    0xFFF56C6C.toInt(), 0xFFFF9800.toInt(), 0xFF67C23A.toInt(), 0xFF2196F3.toInt(), 0xFFA020F0.toInt(),
    0xFFF44336.toInt(), 0xFFE6A23C.toInt(), 0xFF4CAF50.toInt(), 0xFF008B8B.toInt(), 0xFF30336B.toInt()
)

/**
 * How a swatch is drawn and what a color code names, decided from the color or the text alone. Kept free
 * of Android calls, so that it can be unit-tested on the host.
 */
object SwatchColors {
    const val BLACK = 0xFF000000.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()

    /** Relative luminance of an opaque color, from 0 (black) to 1 (white), as WCAG defines it. */
    fun luminance(color: Int): Double {
        fun channel(value: Int): Double {
            val s = value / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color shr 16 and 0xFF) +
            0.7152 * channel(color shr 8 and 0xFF) +
            0.0722 * channel(color and 0xFF)
    }

    /**
     * The color of the tick on a swatch: black or white, whichever of the two contrasts more with the
     * swatch.
     */
    fun markColor(color: Int): Int {
        // A contrast ratio is (lighter + 0.05) / (darker + 0.05). Black is the better of the two as long as
        // (luminance + 0.05) squared is at least 1.05 * 0.05, which is so from a luminance of about 0.18 up.
        val shifted = luminance(color) + 0.05
        return if (shifted * shifted >= 1.05 * 0.05) BLACK else WHITE
    }

    /**
     * Whether a swatch needs an outline to be seen. Colors nearly white would vanish on the dialog in the
     * light theme and colors nearly black in the dark one; every other color stands out in both, by
     * brightness or by hue.
     */
    fun needsOutline(color: Int): Boolean {
        val luminance = luminance(color)
        return luminance > 0.9 || luminance < 0.03
    }

    /** The color code of a color, as the picker shows it: "#33FF22". */
    fun codeOf(color: Int): String =
        "#" + Integer.toHexString(color and 0xFFFFFF).uppercase().padStart(6, '0')

    /**
     * The color a color code names, or null where the text is no color code. A color code is three or
     * six hex digits, as in 33FF22, with or without a # in front and whatever spaces around it. Three
     * digits are short for six, as in CSS: 3F2 is 33FF22.
     */
    fun parse(code: String): Int? {
        val digits = code.trim().removePrefix("#")
        if (digits.length != 3 && digits.length != 6) return null
        val value = digits.fold(0L) { soFar, digit -> soFar * 16 + (hexValue(digit) ?: return null) }
        val full = when (digits.length) {
            3 -> (value and 0xF00) * 0x1100 + (value and 0x0F0) * 0x110 + (value and 0x00F) * 0x11
            else -> value
        }
        return (0xFF000000L or full).toInt()
    }

    private fun hexValue(digit: Char): Int? = when (digit) {
        in '0'..'9' -> digit - '0'
        in 'a'..'f' -> digit - 'a' + 10
        in 'A'..'F' -> digit - 'A' + 10
        else -> null
    }
}

/**
 * Shows the color picker: a Material 3 dialog with a field holding the code of the color chosen and
 * [PICKER_COLORS] as a grid of swatches. It opens on [currentColor], its code in the field and its swatch
 * ticked if it has one.
 *
 * Tapping a swatch puts its code in the field. Typing a code moves the tick to the swatch of that color, if
 * there is one, and takes the tick off all swatches otherwise, so that any color can be chosen, not only
 * the offered ones. A small square in front of the field shows the color the field names.
 *
 * Pressing OK, or Done on the keyboard, hands the color the field names then to [onColorPicked], unless it
 * is still the color the dialog opened with. OK is disabled while the field names no color. Canceling the
 * dialog, or dismissing it, changes nothing.
 *
 * Material Design 3 has no color picker, so the dialog is made of Material Components' own dialog, field
 * and buttons and follows the theme by itself. It replaced a library whose dialog was not Material 3.
 */
fun Context.showColorPicker(@StringRes title: Int, @ColorInt currentColor: Int, onColorPicked: (Int) -> Unit) {
    val content = LayoutInflater.from(this).inflate(R.layout.dialog_color_picker, null) as ViewGroup
    val grid = content.findViewById<SquareCellGrid>(R.id.color_grid)
    val codeLayout = content.findViewById<TextInputLayout>(R.id.color_code_layout)
    val code = content.findViewById<TextInputEditText>(R.id.color_code)
    val dialogInset = resources.getDimensionPixelSize(R.dimen.color_picker_dialog_inset)
    // A swatch is inset into its cell by the layout, so two swatches are twice that apart.
    val gap = 2 * resources.getDimensionPixelSize(R.dimen.color_swatch_inset)
    val outlineWidth = resources.getDimensionPixelSize(R.dimen.color_swatch_outline)
    grid.apply {
        preferredRows = 5
        this.gap = gap
        maxCell = resources.getDimensionPixelSize(R.dimen.color_swatch_max)
        // The grid is all that lies between the dialog's insets, so they come off the dialog's largest width.
        maxWidth = resources.getDimensionPixelSize(R.dimen.color_picker_dialog_max_width) - 2 * dialogInset
    }

    val swatches = HashMap<Int, MaterialButton>()
    val chip = ColorChipDrawable(this)
    codeLayout.setStartIconDrawable(chip)
    var picked: Int? = null
    var dialog: AlertDialog? = null

    /** Makes [color] the color OK applies, or none when null. The tick and the small square follow. */
    fun choose(color: Int?) {
        picked = color
        for ((other, swatch) in swatches) {
            val selected = other == color
            swatch.isSelected = selected
            swatch.setIconResource(if (selected) R.drawable.ic_check else 0)
        }
        chip.color = color
        codeLayout.startIconContentDescription =
            color?.let { getString(R.string.color_chip_description, SwatchColors.codeOf(it)) }
        dialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = color != null
    }

    fun chooseSwatch(color: Int) {
        // Putting the code in the field chooses the color as well, see the watcher below.
        code.setText(SwatchColors.codeOf(color))
    }

    for (color in PICKER_COLORS) {
        val swatch = LayoutInflater.from(this).inflate(R.layout.color_swatch, grid, false) as MaterialButton
        swatch.backgroundTintList = ColorStateList.valueOf(color)
        val mark = SwatchColors.markColor(color)
        swatch.iconTint = ColorStateList.valueOf(mark)
        // A press shows as the tick's color, a quarter opaque, so that it is visible on every swatch.
        swatch.rippleColor = ColorStateList.valueOf((mark and 0x00FFFFFF) or (0x40 shl 24))
        if (SwatchColors.needsOutline(color)) {
            swatch.strokeColor = ColorStateList.valueOf(
                MaterialColors.getColor(swatch, com.google.android.material.R.attr.colorOutline)
            )
            swatch.strokeWidth = outlineWidth
        }
        swatch.contentDescription = getString(R.string.color_swatch_description, SwatchColors.codeOf(color))
        swatch.setOnClickListener { chooseSwatch(color) }
        grid.addView(swatch)
        swatches[color] = swatch
    }

    code.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) {
            codeLayout.error = null
            choose(SwatchColors.parse(s.toString()))
        }
    })
    // The keyboard's Done key stands in for OK.
    code.setOnEditorActionListener { _, action, _ ->
        if (action != EditorInfo.IME_ACTION_DONE) {
            false
        } else {
            if (picked == null) codeLayout.error = getString(R.string.color_code_error)
            else dialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.performClick()
            true
        }
    }
    code.setText(SwatchColors.codeOf(currentColor))

    dialog = MaterialAlertDialogBuilder(this)
        .setTitle(title)
        // Material keeps 24 dp to each side of a dialog and 80 dp above and below, which leaves each
        // swatch a touch target of 46 dp on a 360 dp wide screen and squeezes the swatches to 24 dp on a
        // 320 x 480 dp one. 16 dp everywhere gives the 48 dp that Material asks of a touch target, and
        // leaves the grid its room. (The builder takes pixels, not a dimension resource.)
        .setBackgroundInsetStart(dialogInset)
        .setBackgroundInsetEnd(dialogInset)
        .setBackgroundInsetTop(dialogInset)
        .setBackgroundInsetBottom(dialogInset)
        .setView(content)
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(android.R.string.ok) { _, _ ->
            picked?.let { if (it != currentColor) onColorPicked(it) }
        }
        .create()
    dialog?.window?.showKeyboardOnlyWhenTheFieldIsTapped()
    dialog?.show()
    // Nothing is focused in the dialog then, in particular not the field, which would otherwise be
    // selected for typing; the content takes the focus, as the editor page does for its text box.
    content.requestFocus()
    dialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = picked != null
}

@Suppress("DEPRECATION", "Deprecated")
@SuppressLint("Deprecated")
private fun Window.showKeyboardOnlyWhenTheFieldIsTapped() {
    // The keyboard stays closed until the field is tapped, and when it opens the dialog is made
    // shorter, which the swatches give way to, instead of being pushed up off the screen.
    // Resizing is marked deprecated in favor of apps that handle the keyboard's inset themselves,
    // which is more than one dialog needs; it is still what resizes a dialog.
    setSoftInputMode(
        WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
    )
}

/**
 * A small square of one color: the icon in front of the picker's color code. Where it names no color it
 * is an empty square. Nearly white and nearly black get an outline, as swatches do.
 */
private class ColorChipDrawable(context: Context) : Drawable() {
    private val density = context.resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.resources.getDimensionPixelSize(R.dimen.color_swatch_outline).toFloat()
        color = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutline, 0)
    }
    private val inset = RectF()

    var color: Int? = null
        set(value) {
            field = value
            invalidateSelf()
        }

    override fun draw(canvas: Canvas) {
        val bounds = RectF(getBounds())
        val chosen = color
        if (chosen == null) {
            inset.set(bounds)
            inset.inset(line.strokeWidth / 2, line.strokeWidth / 2)
            canvas.drawRoundRect(inset, radius(), radius(), line)
            return
        }
        fill.color = chosen
        canvas.drawRoundRect(bounds, radius(), radius(), fill)
        if (SwatchColors.needsOutline(chosen)) {
            inset.set(bounds)
            inset.inset(line.strokeWidth / 2, line.strokeWidth / 2)
            canvas.drawRoundRect(inset, radius(), radius(), line)
        }
    }

    private fun radius() = 4 * density

    override fun getIntrinsicWidth() = (32 * density).toInt()

    override fun getIntrinsicHeight() = (32 * density).toInt()

    override fun setAlpha(alpha: Int) {
        fill.alpha = alpha
        line.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fill.colorFilter = colorFilter
        line.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Lays its children out as equally large square cells, row by row. It is the picker's grid.
 *
 * The grid has [preferredRows] rows, and as many columns as it takes, as long as the cells have room. Where
 * the dialog is wider than it is tall (a phone held sideways), it takes fewer rows, so that the cells stay
 * large, instead of shrinking or having to be scrolled.
 *
 * The grid takes the width it is given, up to [maxWidth], and a cell never exceeds [maxCell]. Past either,
 * the grid is no wider than its cells and is centered in the room it has, so that a wide dialog does not get
 * huge swatches.
 */
class SquareCellGrid(context: Context, attrs: AttributeSet? = null) : ViewGroup(context, attrs) {
    var preferredRows = 1
    var gap = 0
    var maxWidth = Int.MAX_VALUE
    var maxCell = Int.MAX_VALUE
    private var columns = 1
    private var cell = 0

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = min(
            room(widthMeasureSpec, paddingLeft + paddingRight),
            max(0, maxWidth - paddingLeft - paddingRight)
        )
        val height = room(heightMeasureSpec, paddingTop + paddingBottom)
        val count = max(1, childCount)
        // Of all the numbers of rows up to the preferred one, take the one with the largest cells; of two
        // with cells of a size, the one with more rows, which is the usual look.
        var bestRows = 1
        var bestCell = 0
        for (rows in 1..min(preferredRows, count)) {
            val columnsHere = (count + rows - 1) / rows
            val fitsWidth = (width - gap * (columnsHere - 1)) / columnsHere
            val fitsHeight = (height - gap * (rows - 1)) / rows
            val size = min(maxCell, min(fitsWidth, fitsHeight))
            if (size >= bestCell) {
                bestRows = rows
                bestCell = size
            }
        }
        columns = (count + bestRows - 1) / bestRows
        cell = max(0, bestCell)
        for (i in 0 until childCount) {
            getChildAt(i).measure(
                MeasureSpec.makeMeasureSpec(cell, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(cell, MeasureSpec.EXACTLY)
            )
        }
        setMeasuredDimension(
            resolveSizeAndState(gridWidth() + paddingLeft + paddingRight, widthMeasureSpec, 0),
            resolveSizeAndState(gridHeight() + paddingTop + paddingBottom, heightMeasureSpec, 0)
        )
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val spare = max(0, right - left - paddingLeft - paddingRight - gridWidth()) / 2
        for (i in 0 until childCount) {
            val column = i % columns
            val row = i / columns
            val offset = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) {
                (columns - 1 - column) * (cell + gap)
            } else {
                column * (cell + gap)
            }
            val x = paddingLeft + spare + offset
            val y = paddingTop + row * (cell + gap)
            getChildAt(i).layout(x, y, x + cell, y + cell)
        }
    }

    override fun generateDefaultLayoutParams(): LayoutParams =
        LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)

    /** The space a measure spec leaves, or any amount when it does not say. */
    private fun room(spec: Int, padding: Int): Int = when (MeasureSpec.getMode(spec)) {
        MeasureSpec.UNSPECIFIED -> Int.MAX_VALUE
        else -> max(0, MeasureSpec.getSize(spec) - padding)
    }

    private fun gridWidth() = columns * cell + gap * (columns - 1)

    private fun gridHeight(): Int {
        val rows = (max(1, childCount) + columns - 1) / columns
        return rows * cell + gap * (rows - 1)
    }
}
