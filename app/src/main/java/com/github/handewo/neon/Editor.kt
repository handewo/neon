package com.github.handewo.neon

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.text.format.Formatter
import android.util.TypedValue
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.shape.ShapeAppearanceModel
import com.google.android.material.slider.Slider
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.RoundingMode
import java.text.NumberFormat

/** How far the text field's frame stands from the page's edges, as the other fields do. */
private const val BOX_MARGIN_DP = 13

/** What two buttons of one row have between them, as Font color and Background have (`activity_editor.xml`). */
private const val INNER_MARGIN_DP = 5

/** The space above the text field's frame, so that its label does not touch the app bar. */
private const val BOX_TOP_MARGIN_DP = 8

/**
 * The document type a backup is saved as. Android does not know it, which keeps the file picker
 * from replacing the name's ".yaml" by what it knows for a type.
 */
private const val BACKUP_MIME = "application/yaml"

class EditorActivity : AppCompatActivity() {

    private lateinit var editorStatusDao: EditorStatusDao
    private val applicationScope
        get() = (application as NeonApplication).applicationScope
    private val restoreState = EditorRestoreState()

    private val textChangeWatcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) {
            restoreState.onEdited(EditorField.TEXT)
        }
    }

    /** Applies one stored setting, unless the user already changed it on this instance. */
    private inline fun restore(field: EditorField, apply: () -> Unit) {
        if (restoreState.shouldRestore(field)) apply()
    }

    // What a phone that has stored nothing yet starts with, until the stored settings are read.
    private var fontSize = Defaults.FONT_SIZE
    private var editText: DotMatrixEditText? = null
    private lateinit var textLayout: TextInputLayout
    private var textScroller: TextScroller? = null
    private lateinit var fontSizeSeekBar: Slider
    private lateinit var speedSeekBar: Slider
    private lateinit var shadowSeekBar: Slider
    private lateinit var pixelSizeSeekBar: Slider
    private lateinit var cutoutSwitch: SwitchMaterial
    private lateinit var verticalSwitch: SwitchMaterial
    private lateinit var forceScrollSwitch: SwitchMaterial
    private lateinit var previewSwitch: SwitchMaterial
    private lateinit var boldButton: MaterialButton
    private lateinit var italicButton: MaterialButton
    private lateinit var reverseSwitch: SwitchMaterial
    private lateinit var fontMenu: MaterialAutoCompleteTextView
    private lateinit var styleMenu: MaterialAutoCompleteTextView
    private lateinit var fontStore: FontStore
    private lateinit var orientationMenu: MaterialAutoCompleteTextView
    private lateinit var historyStore: HistoryStore

    /** Opens the history; an entry picked there is put on the controls. */
    private val openHistory = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val status = result.data?.getStatus()
        if (result.resultCode == RESULT_OK && status != null) loadStatus(status)
    }

    /** Opens the system's file picker for a font; the file picked comes back through it. */
    private val openFontFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importFont(uri)
    }

    private lateinit var backupStore: BackupStore

    /** What was chosen in the Export dialog, until the file picker has returned. */
    private var exportChoice: ExportChoice? = null

    /**
     * Android can end this activity while the file picker is open, and build it again for the
     * file picked. The choice travels in the instance state, so that it is not lost then.
     */
    private class ExportChoice(val settings: Boolean, val history: Boolean, val fonts: Boolean) {
        fun into(bundle: Bundle) {
            bundle.putBoolean("settings", settings)
            bundle.putBoolean("history", history)
            bundle.putBoolean("fonts", fonts)
        }

        companion object {
            fun from(bundle: Bundle?): ExportChoice? = bundle?.let {
                ExportChoice(it.getBoolean("settings"), it.getBoolean("history"), it.getBoolean("fonts"))
            }
        }
    }

    /**
     * Saves a backup where the user says. The file picker makes the document and gives it here;
     * what goes into it was chosen before.
     */
    private val createBackupFile = registerForActivityResult(ActivityResultContracts.CreateDocument(BACKUP_MIME)) { uri ->
        // Without the choice, which can happen only when its state was lost, the settings and the history go in.
        val choice = exportChoice ?: ExportChoice(settings = true, history = true, fonts = false)
        exportChoice = null
        if (uri != null) exportBackup(uri, choice)
    }

    /** Opens the system's file picker for a backup; the file picked comes back through it. */
    private val openBackupFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) readBackup(uri)
    }
    private var fontColor = Defaults.FONT_COLOR
    private var bgColor = Defaults.BG_COLOR
    private var speed: Long = Defaults.SPEED
    private var cutout: Boolean = false
    private var verticalMode: Boolean = false
    private var forceScroll: Boolean = false
    /** Whether the text walks the other way: in from the left, or down from the top. */
    private var reverse: Boolean = false
    /** The id of the font file the text is drawn in (see [FontStore]), or null for the phone's own font. */
    private var font: String? = null
    /** Whether the text is drawn bold, and whether italic: either, both or neither. */
    private var bold: Boolean = false
    private var italic: Boolean = false
    /** Whether the text box is the display's preview, or a plain editor at a comfortable size. */
    private var preview: Boolean = true
    /** What the text looks like: the user's own settings, or a style of the app's own that fixes them. */
    private var style: DisplayStyle = DisplayStyle.PLAIN
    /** The size of the dots where the style has any: one of [DotMath.LEVELS], the smallest first. */
    private var pixelSize: Int = DotMath.SMALLEST
    /** The text color of the theme, which the box has as a plain editor. */
    private lateinit var editorTextColors: ColorStateList
    /**
     * What the box's frame gives it as a text field, read before the preview takes the frame for
     * itself: the box's outline, corners, color and padding.
     */
    private lateinit var fieldShape: ShapeAppearanceModel
    private var fieldStrokeWidth = 0
    private var fieldStrokeWidthFocused = 0
    private var fieldBoxBackgroundColor = 0
    private var fieldPaddingLeft = 0
    private var fieldPaddingTop = 0
    private var fieldPaddingRight = 0
    private var fieldPaddingBottom = 0
    /** What Enter does in the box as its layout gives it, which the preview keeps. */
    private var boxImeOptions = 0
    private var shadow = Defaults.SHADOW
    private var orientation = 0


    /**
     * What the text box shows the text in while it is the preview: the settings, or what the style
     * fixes in their place.
     */
    private val look: Look
        get() = style.lookOf(fontColor, bgColor, shadow, font, bold, italic)

    /** The display's color and glow go on the text box only while it is the preview. */
    private fun updateEditorFontColor() {
        if (!preview) return
        val look = look
        editText?.setTextColor(look.fontColor)
        editText?.setShadowLayer(
            look.shadow,
            0f,
            0f,
            look.fontColor
        )
        // Where the screen lights its dots in the user's font color, they take a new one.
        look.screen?.let { screen -> editText?.dots?.let { it.screen = screen } }
    }

    /**
     * The display's background goes on the text box's frame only while it is the preview, and
     * the dots of the style's screen with it: as the preview, the box shows the text as dots
     * wherever the display does.
     */
    private fun updateEditorBgColor() {
        if (!preview) return
        val look = look
        textLayout.boxBackgroundColor = look.bgColor
        editText?.dots?.let { dots ->
            // As wide as the display's dots are on this screen, at the size the user chose.
            dots.pitch = DotMath.pitch(resources.displayMetrics.density, pixelSize)
            dots.screen = look.screen
        }
    }

    /** The chosen font and its style go on the text box only while it is the preview. */
    private fun updateEditorTypeface() {
        val look = look
        editText?.setTypeface(
            if (preview) fontStore.typeface(look.font) ?: Typeface.DEFAULT else Typeface.DEFAULT,
            textStyle(preview && look.bold, preview && look.italic)
        )
        // Lines are higher or lower in another font, so the box is laid out again, now and once
        // more after that layout, when the new line height is known.
        textScroller?.refresh()
        editText?.post { textScroller?.refresh() }
    }

    /**
     * Puts the font [id], null for the phone's own font, on its control: a list of the phone's
     * font, the chosen one and a way to pick a file. The chosen font's file can be gone, when a
     * backup brought back the settings and not the fonts; the control then shows the phone's
     * font, which is what is drawn.
     */
    private fun showFont(id: String?) {
        font = id
        val own = getString(R.string.font_default)
        val name = id?.let { fontStore.name(it) }
        val items = mutableListOf(own)
        if (name != null) items += name
        items += getString(R.string.font_choose_file)
        fontMenu.setSimpleItems(items.toTypedArray())
        fontMenu.setText(name ?: own, false)
    }

    /**
     * Puts the style [value] on its control and on the page. Under Plain the look is the user's
     * own, and the rows of its settings are on the page. Under a style of the app's own the rows
     * of what it fixes are gone. What the user set on them stays, and is on the page again under
     * Plain. The box takes the style's look where the other settings are put on it.
     */
    private fun showStyle(value: DisplayStyle) {
        style = value
        styleMenu.setText(getString(value.nameRes), false)
        showRowsTheStyleLeaves()
    }

    /**
     * Puts on the page the rows that mean something under the style: those of the settings a style
     * fixes are on it only while the text is Plain, and the size of the dots only under a style
     * that has dots.
     */
    private fun showRowsTheStyleLeaves() {
        val fixed = style.fixes
        /** Takes a view off the page where the style fixes any of [settings], and says whether it did. */
        fun gone(id: Int, vararg settings: EditorField): Boolean {
            val isGone = settings.any { it in fixed }
            findViewById<View>(id).visibility = if (isGone) View.GONE else View.VISIBLE
            return isGone
        }
        gone(R.id.scrolling_shadow, EditorField.SHADOW)
        // The colors: each button by its own setting, and the row where both are the style's. The
        // LED message board fixes the background and leaves the font color, which lights its LEDs.
        val noFontColor = gone(R.id.font_color_button, EditorField.FONT_COLOR)
        val noBackground = gone(R.id.background_color_button, EditorField.BG_COLOR)
        findViewById<View>(R.id.color_button).visibility =
            if (noFontColor && noBackground) View.GONE else View.VISIBLE
        // A button alone in the row reaches the edge that the other one left: as wide as the fields.
        val fontColor = findViewById<View>(R.id.font_color_button)
        val params = fontColor.layoutParams as ViewGroup.MarginLayoutParams
        val margin = if (noBackground) 0 else dp(INNER_MARGIN_DP)
        if (params.marginEnd != margin) {
            params.marginEnd = margin
            // The layout hears of it only when the parameters are handed back.
            fontColor.layoutParams = params
        }
        gone(R.id.text_style_buttons, EditorField.BOLD, EditorField.ITALIC)
        gone(R.id.font_layout, EditorField.FONT)
        findViewById<View>(R.id.pixel_size_layout).visibility =
            if (style.screen == null) View.GONE else View.VISIBLE
    }

    /** Draws in the style [value], as the user chooses it on its control, from now on. */
    private fun useStyle(value: DisplayStyle) {
        showStyle(value)
        updateEditorFontColor()
        updateEditorBgColor()
        updateEditorTypeface()
        updateScroller()
    }

    /** Draws with the font [id], null for the phone's own font, from now on. */
    private fun useFont(id: String?) {
        restoreState.onEdited(EditorField.FONT)
        showFont(id)
        updateEditorTypeface()
        // The font that was set before may be used by nothing from now on.
        applicationScope.launch { historyStore.fontChanged(font) }
    }

    /** Copies the file that was picked into the app, and draws with it when it is a font. */
    private fun importFont(uri: Uri) {
        lifecycleScope.launch {
            val scroll = findViewById<View>(R.id.editor_scroll)
            when (val imported = fontStore.import(uri)) {
                is FontImport.Stored -> useFont(imported.id)
                FontImport.NotAFont ->
                    Snackbar.make(scroll, R.string.font_not_a_font, Snackbar.LENGTH_LONG).show()
                FontImport.Unreadable ->
                    Snackbar.make(scroll, R.string.font_unreadable, Snackbar.LENGTH_LONG).show()
            }
        }
    }

    /** The display's font size goes on the text box only while it is the preview. */
    private fun updateEditorTextSize() {
        if (preview) editText?.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSize.toFloat())
    }

    private fun updateEditorMode() {
        // Single-line mode draws line breaks as spaces and gives the keyboard no Enter
        // key, so vertical mode has to leave it, and the plain editor too: there a long
        // text wraps, whatever the mode, and may take as many lines as fit on a screen.
        // The mode also decides how many lines the box may have, so the text scroller,
        // which owns that, has to lay the text out again.
        val singleLine = preview && !verticalMode
        editText?.isSingleLine = singleLine
        editText?.setHorizontallyScrolling(singleLine)
        // In horizontal mode a line break would only be a space on the display, so Enter is
        // "Done" in the plain editor there. Anywhere else Enter is what the layout makes of
        // it, in a box of several lines. This comes after setSingleLine(), which decides
        // about the Enter key first, and has to undo what a mode before left.
        editText?.imeOptions = if (!preview && !verticalMode) EditorInfo.IME_ACTION_DONE else boxImeOptions
        textScroller?.refresh()
    }

    /** Keeps the text box's preview in step with the settings. */
    private fun updateScroller() {
        val scroller = textScroller ?: return
        scroller.speed = speed
        scroller.vertical = verticalMode
        scroller.forceScroll = forceScroll
        scroller.reverse = reverse
        // With the preview off, the box is an ordinary editor that wraps its text.
        scroller.plainEditor = !preview
        // The box shows the scrolling while it is the preview and is not being edited in.
        scroller.active = preview && editText?.hasFocus() != true
    }

    /**
     * Puts the preview switch's state on the text box. On, it is the display's preview, in its
     * size, colors and scrolling, with nothing around it. Off, it is an outlined text field
     * that wraps its text, to type a long text by, whatever the font size the display will use.
     */
    private fun showPreview(value: Boolean) {
        preview = value
        previewSwitch.isChecked = value
        if (value) {
            showBoxAsPreview()
            updateEditorTextSize()
            updateEditorFontColor()
            updateEditorBgColor()
        } else {
            showBoxAsTextField()
            editText?.let { editor ->
                editor.setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.editor_text_size))
                editor.setTextColor(editorTextColors)
                // A shadow of no radius is no glow.
                editor.setShadowLayer(0f, 0f, 0f, 0)
            }
        }
        updateEditorMode()
        updateEditorTypeface()
        updateScroller()
    }

    /**
     * Nothing around the box: as the preview it is the display's own, from edge to edge. The
     * frame stays, as the box's background: the library puts it there once and never again, so
     * it is not taken away, only drawn without outline or corners and in the display's color.
     */
    private fun showBoxAsPreview() {
        textLayout.isHintEnabled = false
        textLayout.boxStrokeWidth = 0
        textLayout.boxStrokeWidthFocused = 0
        textLayout.boxBackgroundColor = bgColor
        textLayout.shapeAppearanceModel = ShapeAppearanceModel.builder().setAllCornerSizes(0f).build()
        setBoxMargins(0, 0)
        // The frame's padding is for a text field. The preview keeps the space the box had above
        // and below its text before it had a frame.
        editText?.setPadding(
            0,
            resources.getDimensionPixelSize(R.dimen.editor_box_padding_top),
            0,
            resources.getDimensionPixelSize(R.dimen.editor_box_padding_bottom)
        )
    }

    /**
     * An outlined text field again, inset like the other fields of the page, and a plain editor:
     * it shows no dots.
     */
    private fun showBoxAsTextField() {
        editText?.dots?.screen = null
        textLayout.isHintEnabled = true
        // The frame hands its label to the box when the label is switched off, and does not
        // take it back by itself.
        textLayout.hint = getString(R.string.editor_text_label)
        textLayout.boxStrokeWidth = fieldStrokeWidth
        textLayout.boxStrokeWidthFocused = fieldStrokeWidthFocused
        textLayout.boxBackgroundColor = fieldBoxBackgroundColor
        textLayout.shapeAppearanceModel = fieldShape
        setBoxMargins(BOX_MARGIN_DP, BOX_TOP_MARGIN_DP)
        editText?.setPadding(fieldPaddingLeft, fieldPaddingTop, fieldPaddingRight, fieldPaddingBottom)
    }

    private fun dp(value: Int) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    /** How far the box's frame stands from the page's edges, and from what is above it, in dp. */
    private fun setBoxMargins(sides: Int, top: Int) {
        textLayout.layoutParams = (textLayout.layoutParams as ViewGroup.MarginLayoutParams).apply {
            marginStart = dp(sides)
            marginEnd = dp(sides)
            topMargin = dp(top)
        }
    }

    /** Leaves the text box: the keyboard goes away, and the box shows the scrolling instead. */
    private fun releaseTextFocus() {
        val editor = editText ?: return
        if (editor.hasFocus()) editor.clearFocus()
        WindowCompat.getInsetsController(window, editor).hide(WindowInsetsCompat.Type.ime())
    }

    /** Makes a control leave the text box as soon as it is touched. */
    @SuppressLint("ClickableViewAccessibility")
    private fun leaveTextBoxOnTouch(control: View) {
        control.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) releaseTextFocus()
            false
        }
    }

    /** Puts one setting on its control, as the stored settings and the history both do. */
    private fun showText(value: String) {
        editText?.setText(value)
    }

    private fun showFontSize(value: Float) {
        fontSize = value.toInt()
        updateEditorTextSize()
        fontSizeSeekBar.value = value
    }

    private fun showSpeed(value: Long) {
        speed = value
        speedSeekBar.value = value.toFloat()
    }

    private fun showShadow(value: Float) {
        shadow = value
        shadowSeekBar.value = value
    }

    /** Puts the size of the dots on its slider, as one of the [DotMath.LEVELS] there are. */
    private fun showPixelSize(value: Int) {
        pixelSize = value.coerceIn(DotMath.SMALLEST, DotMath.LEVELS)
        pixelSizeSeekBar.value = pixelSize.toFloat()
    }

    private fun showOrientation(value: Int) {
        val labels = resources.getStringArray(R.array.orientation_options)
        orientation = value.coerceIn(0, labels.lastIndex)
        orientationMenu.setText(labels[orientation], false)
    }

    private fun showCutout(value: Boolean) {
        cutout = value
        cutoutSwitch.isChecked = value
    }

    private fun showVerticalMode(value: Boolean) {
        verticalMode = value
        verticalSwitch.isChecked = value
    }

    private fun showForceScroll(value: Boolean) {
        forceScroll = value
        forceScrollSwitch.isChecked = value
    }

    private fun showBold(value: Boolean) {
        bold = value
        boldButton.isChecked = value
    }

    private fun showItalic(value: Boolean) {
        italic = value
        italicButton.isChecked = value
    }

    private fun showReverse(value: Boolean) {
        reverse = value
        reverseSwitch.isChecked = value
    }

    /** A stored value is limited to what its slider can show. */
    private fun withinSlider(value: Int, slider: Slider): Float =
        value.toFloat().coerceIn(slider.valueFrom, slider.valueTo)

    private fun withinSlider(value: Long, slider: Slider): Float =
        value.toFloat().coerceIn(slider.valueFrom, slider.valueTo)

    private fun withinSlider(value: Float, slider: Slider): Float =
        value.coerceIn(slider.valueFrom, slider.valueTo)

    /**
     * Puts a configuration on every control, as if the user had chosen it: this is what
     * picking an entry in the history does, and importing settings. The history does not say
     * whether the box is the preview, so only [withPreview] puts that on the switch.
     */
    private fun loadStatus(status: EditorStatus, withPreview: Boolean = false) {
        // A configuration asked for outranks anything a restore still in flight might apply.
        EditorField.entries.forEach(restoreState::onEdited)
        restoreState.withStoredValues {
            if (withPreview) showPreview(status.preview)
            showText(status.text)
            showFontSize(withinSlider(status.fontSize, fontSizeSeekBar))
            showSpeed(withinSlider(status.speed, speedSeekBar).toLong())
            showShadow(withinSlider(status.shadow, shadowSeekBar))
            showOrientation(status.orientation)
            showCutout(status.cutout)
            showVerticalMode(status.verticalMode)
            showForceScroll(status.forceScroll)
            showFont(status.font)
            showBold(status.bold)
            showItalic(status.italic)
            showReverse(status.reverse)
            showStyle(DisplayStyle.fromId(status.style))
            showPixelSize(status.pixelSize)
            fontColor = status.fontColor
            bgColor = status.bgColor
        }
        updateEditorFontColor()
        updateEditorBgColor()
        updateEditorTypeface()
        updateEditorMode()
        updateScroller()
        saveEditorStatus()
    }

    /** The editor's current state, as it is stored. */
    private fun currentStatus() = EditorStatus(
        id = 1,
        text = editText?.text.toString(),
        fontSize = fontSize,
        fontColor = fontColor,
        speed = speed,
        bgColor = bgColor,
        cutout = cutout,
        shadow = shadow,
        orientation = orientation,
        verticalMode = verticalMode,
        forceScroll = forceScroll,
        reverse = reverse,
        preview = preview,
        font = font,
        bold = bold,
        italic = italic,
        style = style.id,
        pixelSize = pixelSize
    )

    /** The font the stored settings were last saved with, to tell when a save leaves a font unused. */
    private var savedFont: String? = null

    private fun saveEditorStatus() {
        // Saving before the stored status has been read would overwrite it with defaults.
        if (!restoreState.isLoaded || !::editorStatusDao.isInitialized) return
        val editorStatus = currentStatus()
        val fontBefore = savedFont
        savedFont = editorStatus.font
        applicationScope.launch {
            editorStatusDao.save(editorStatus)
            // The settings were saved with another font before: that one may be used by nothing now.
            if (editorStatus.font != fontBefore) historyStore.fontChanged(null)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_editor)

        // Keep the cursor out of the text box until it is tapped, so that the box starts out
        // as the live preview. A ScrollView offers focus to its content first, hence this.
        findViewById<View>(R.id.editor_scroll).requestFocus()

        textLayout = findViewById(R.id.editor_text_layout)
        editText = findViewById(R.id.editor_text)
        editText?.addTextChangedListener(textChangeWatcher)
        fontSizeSeekBar = findViewById(R.id.font_size_seekbar)
        speedSeekBar = findViewById(R.id.speed_seekbar)
        val displayButton = findViewById<FloatingActionButton>(R.id.display_button)
        val fontColorButton = findViewById<Button>(R.id.font_color_button)
        val bgColorButton = findViewById<Button>(R.id.background_color_button)
        cutoutSwitch = findViewById(R.id.cutout_switch)
        verticalSwitch = findViewById(R.id.vertical_switch)
        forceScrollSwitch = findViewById(R.id.force_scroll_switch)
        previewSwitch = findViewById(R.id.preview_switch)
        boldButton = findViewById(R.id.bold_button)
        italicButton = findViewById(R.id.italic_button)
        reverseSwitch = findViewById(R.id.reverse_switch)
        fontMenu = findViewById(R.id.font_view)
        styleMenu = findViewById(R.id.style_view)
        fontStore = FontStore(applicationContext)
        backupStore = BackupStore(applicationContext, fontStore)
        exportChoice = ExportChoice.from(savedInstanceState?.getBundle("export_choice"))
        shadowSeekBar = findViewById(R.id.shadow_seekbar)
        pixelSizeSeekBar = findViewById(R.id.pixel_size_seekbar)
        orientationMenu = findViewById(R.id.orientation_view)
        val database = AppDatabase.getDatabase(applicationContext)
        editorStatusDao = database.editorStatusDao()
        historyStore = HistoryStore(database.historyDao(), editorStatusDao, fontStore)
        // The phone's own font, until the stored settings say otherwise.
        showFont(null)
        // Plain, until the stored settings say otherwise.
        styleMenu.setSimpleItems(DisplayStyle.entries.map { getString(it.nameRes) }.toTypedArray())
        showStyle(DisplayStyle.PLAIN)
        // What the box has from its layout alone, read before the preview puts anything on it.
        editText?.let { editor ->
            editorTextColors = editor.textColors ?: ColorStateList.valueOf(editor.currentTextColor)
            fieldPaddingLeft = editor.paddingLeft
            fieldPaddingTop = editor.paddingTop
            fieldPaddingRight = editor.paddingRight
            fieldPaddingBottom = editor.paddingBottom
            boxImeOptions = editor.imeOptions
        }
        fieldShape = textLayout.shapeAppearanceModel
        fieldStrokeWidth = textLayout.boxStrokeWidth
        fieldStrokeWidthFocused = textLayout.boxStrokeWidthFocused
        fieldBoxBackgroundColor = textLayout.boxBackgroundColor
        // The page starts with the preview on: no frame around the box. The layout leaves the
        // frame's label on, for the outline gets its gap behind the label only from such a start.
        showBoxAsPreview()
        // Out of the text box and while "Live preview" is on, the text in the box is a live
        // preview of the display: in size, colors and scrolling. Inside it, the box is an
        // ordinary editor. With the preview off, it is one at a comfortable size, whatever the
        // font size the display will use.
        editText?.let { editor ->
            val scroller = TextScroller(editor)
            textScroller = scroller
            editor.onFocusChangeListener = View.OnFocusChangeListener { _, hasFocus ->
                scroller.active = preview && !hasFocus
            }
        }
        // The box is the preview by default, and shows what the display will from the first
        // launch on.
        updateEditorTextSize()
        updateEditorFontColor()
        updateEditorBgColor()
        updateEditorTypeface()
        updateScroller()
        // Restore editor status. The restore is never canceled: it skips only the
        // settings the user has already changed on this instance (see EditorRestoreState).
        lifecycleScope.launch {
            val lastStatus = editorStatusDao.getLastStatus()
            savedFont = lastStatus?.font
            if (lastStatus != null) {
                restoreState.withStoredValues {
                    restore(EditorField.TEXT) { showText(lastStatus.text) }
                    restore(EditorField.FONT_SIZE) {
                        showFontSize(withinSlider(lastStatus.fontSize, fontSizeSeekBar))
                    }
                    restore(EditorField.SPEED) {
                        showSpeed(withinSlider(lastStatus.speed, speedSeekBar).toLong())
                    }
                    restore(EditorField.SHADOW) { showShadow(withinSlider(lastStatus.shadow, shadowSeekBar)) }
                    restore(EditorField.ORIENTATION) { showOrientation(lastStatus.orientation) }
                    restore(EditorField.CUTOUT) { showCutout(lastStatus.cutout) }
                    restore(EditorField.VERTICAL_MODE) { showVerticalMode(lastStatus.verticalMode) }
                    restore(EditorField.FORCE_SCROLL) { showForceScroll(lastStatus.forceScroll) }
                    restore(EditorField.FONT) { showFont(lastStatus.font) }
                    restore(EditorField.BOLD) { showBold(lastStatus.bold) }
                    restore(EditorField.REVERSE) { showReverse(lastStatus.reverse) }
                    restore(EditorField.ITALIC) { showItalic(lastStatus.italic) }
                    restore(EditorField.STYLE) { showStyle(DisplayStyle.fromId(lastStatus.style)) }
                    restore(EditorField.PIXEL_SIZE) { showPixelSize(lastStatus.pixelSize) }
                    restore(EditorField.PREVIEW) { showPreview(lastStatus.preview) }
                    restore(EditorField.FONT_COLOR) { fontColor = lastStatus.fontColor }
                    restore(EditorField.BG_COLOR) { bgColor = lastStatus.bgColor }
                }
                updateEditorFontColor()
                updateEditorBgColor()
                updateEditorTypeface()
                updateEditorMode()
            } else {
                showOrientation(0)
                // First launch: create the row that later saves replace. It runs before the
                // editor is allowed to save, so it can never land on top of a save.
                editorStatusDao.save(currentStatus())
            }
            restoreState.markLoaded()
            updateScroller()
        }
        fontColorButton.setOnClickListener {
            releaseTextFocus()
            showColorPicker(R.string.font_color, fontColor) { color ->
                restoreState.onEdited(EditorField.FONT_COLOR)
                fontColor = color
                updateEditorFontColor()
                updateScroller()
            }
        }

        bgColorButton.setOnClickListener {
            releaseTextFocus()
            showColorPicker(R.string.background_color, bgColor) { color ->
                restoreState.onEdited(EditorField.BG_COLOR)
                bgColor = color
                updateEditorBgColor()
                updateScroller()
            }
        }

        displayButton.setOnClickListener {
            val status = currentStatus()
            // What goes on display is kept in the history, unless the newest entry already
            // shows the same. There is nothing to keep about an empty text.
            if (status.text.isNotBlank()) {
                applicationScope.launch { historyStore.add(status) }
            }
            startActivity(Intent(this, DisplayActivity::class.java).apply { putStatus(status) })
        }

        // At the end of the page: what the user wants to keep for good is saved from here, and
        // what went on display before comes back from the history.
        findViewById<Button>(R.id.save_button).setOnClickListener { keepStatus() }
        findViewById<Button>(R.id.history_button).setOnClickListener {
            openHistory.launch(Intent(this, HistoryActivity::class.java))
        }

        cutoutSwitch.setOnCheckedChangeListener { _, isChecked ->
            restoreState.onEdited(EditorField.CUTOUT)
            cutout = isChecked
        }

        verticalSwitch.setOnCheckedChangeListener { _, isChecked ->
            restoreState.onEdited(EditorField.VERTICAL_MODE)
            verticalMode = isChecked
            updateEditorMode()
            updateScroller()
        }

        forceScrollSwitch.setOnCheckedChangeListener { _, isChecked ->
            restoreState.onEdited(EditorField.FORCE_SCROLL)
            forceScroll = isChecked
            updateScroller()
        }

        // Each can be on by itself, and both can be: the text is then drawn bold, italic, or
        // bold and italic.
        boldButton.addOnCheckedChangeListener { _, isChecked ->
            restoreState.onEdited(EditorField.BOLD)
            bold = isChecked
            updateEditorTypeface()
            updateScroller()
        }
        italicButton.addOnCheckedChangeListener { _, isChecked ->
            restoreState.onEdited(EditorField.ITALIC)
            italic = isChecked
            updateEditorTypeface()
            updateScroller()
        }

        // On, the text comes in from the left, or down from the top, on the display and in the box.
        reverseSwitch.setOnCheckedChangeListener { _, isChecked ->
            restoreState.onEdited(EditorField.REVERSE)
            reverse = isChecked
            updateScroller()
        }

        // Switched off, the box is there to type by, so the keyboard stays open. Switched on,
        // it is the preview, which scrolls only while the cursor is out of it.
        previewSwitch.setOnCheckedChangeListener { _, isChecked ->
            restoreState.onEdited(EditorField.PREVIEW)
            if (isChecked) releaseTextFocus()
            showPreview(isChecked)
        }

        fontSizeSeekBar.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                restoreState.onEdited(EditorField.FONT_SIZE)
                fontSize = value.toInt()
                updateEditorTextSize()
                updateScroller()
            }
        }
        fontSizeSeekBar.setLabelFormatter { value: Float ->
            val format = NumberFormat.getNumberInstance()
            format.roundingMode = RoundingMode.DOWN
            format.maximumFractionDigits = 0
            format.format(value.toDouble())
        }
        speedSeekBar.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                restoreState.onEdited(EditorField.SPEED)
                speed = value.toLong()
                updateScroller()
            }
        }
        speedSeekBar.setLabelFormatter { value: Float ->
            val format = NumberFormat.getNumberInstance()
            format.roundingMode = RoundingMode.DOWN
            format.maximumFractionDigits = 0
            format.format(value.toDouble())
        }
        shadowSeekBar.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                restoreState.onEdited(EditorField.SHADOW)
                shadow = value
                updateEditorFontColor()
                updateScroller()
            }
        }
        // The size of the dots, in the steps there are. The box's dots follow at once.
        pixelSizeSeekBar.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                restoreState.onEdited(EditorField.PIXEL_SIZE)
                showPixelSize(value.toInt())
                updateEditorBgColor()
                updateScroller()
            }
        }
        pixelSizeSeekBar.setLabelFormatter { value: Float -> value.toInt().toString() }
        orientationMenu.setOnItemClickListener { _, _, position, _ ->
            restoreState.onEdited(EditorField.ORIENTATION)
            orientation = position
        }

        // The list holds the phone's own font, the chosen font when there is one, and last the
        // way to pick a file. Picking a file changes nothing until the file has arrived.
        fontMenu.setOnItemClickListener { _, _, position, _ ->
            val name = font?.let { fontStore.name(it) }
            val own = getString(R.string.font_default)
            when {
                position == 0 -> if (font != null) useFont(null)
                name != null && position == 1 -> Unit
                else -> {
                    // The field shows what was picked after this returns, so it is put right again.
                    openFontFile.launch(arrayOf("*/*"))
                    fontMenu.post { fontMenu.setText(name ?: own, false) }
                }
            }
        }

        // A style of the app's own fixes the colors, the glow, the font and its style. What the
        // user set them to stays, and is what the text is drawn in under Plain again.
        styleMenu.setOnItemClickListener { _, _, position, _ ->
            restoreState.onEdited(EditorField.STYLE)
            val chosen = DisplayStyle.entries.getOrElse(position) { return@setOnItemClickListener }
            useStyle(chosen)
        }

        // Touching a setting shows the scrolling, so each of these starts by leaving the box. The
        // Live preview switch is handled where it is bound.
        listOf(
            fontSizeSeekBar,
            speedSeekBar,
            shadowSeekBar,
            pixelSizeSeekBar,
            cutoutSwitch,
            verticalSwitch,
            forceScrollSwitch,
            boldButton,
            italicButton,
            reverseSwitch
        )
            .forEach { leaveTextBoxOnTouch(it) }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.editor_menu, menu)
        return true
    }

    /** Saves what the editor shows now, to keep it for good at the top of the history. */
    private fun keepStatus() {
        val status = currentStatus()
        if (status.text.isBlank()) {
            tell(getString(R.string.nothing_to_save))
            return
        }
        applicationScope.launch {
            val kept = try {
                historyStore.keep(status)
            } catch (e: Exception) {
                // The database can fail.
                null
            }
            withContext(Dispatchers.Main.immediate) {
                if (isDestroyed || kept == null) return@withContext
                tell(getString(if (kept) R.string.config_saved else R.string.config_already_saved))
            }
        }
    }

    // ---- Export and Import in the menu: backups (issue #4) ----

    /** Asks what goes into the backup, then has the user say where it is saved. */
    private fun askWhatToExport() {
        lifecycleScope.launch {
            val history = historyStore.all()
            // A font is what makes a backup large, so the box says how large. A font is read only when it goes into the file.
            val fonts = backupStore.fontsOf(currentStatus(), history).map { it.size }
            askWhichParts(
                title = R.string.export_title, hint = 0, settings = true, historyCount = history.size,
                fontSizes = fonts, fontsTicked = false
            ) { settings, withHistory, withFonts ->
                exportChoice = ExportChoice(settings, withHistory, withFonts)
                createBackupFile.launch(getString(R.string.backup_file_name))
            }
        }
    }

    /**
     * Writes the backup to the file that was picked. The work is not this activity's: the file is
     * written out even if the activity is gone meanwhile.
     */
    private fun exportBackup(uri: Uri, choice: ExportChoice) {
        val settings = currentStatus().takeIf { choice.settings }
        applicationScope.launch {
            val saved = try {
                val history = if (choice.history) historyStore.all() else null
                // The fonts are those the settings and the history are drawn in, as the box said,
                // whichever of the two goes into the file.
                val fonts = if (choice.fonts) backupStore.fontsOf(currentStatus(), historyStore.all()) else listOf()
                backupStore.write(uri, Backup(settings, history, fonts))
                true
            } catch (e: Exception) {
                false
            }
            withContext(Dispatchers.Main.immediate) {
                if (isDestroyed) return@withContext
                tell(getString(if (saved) R.string.backup_saved else R.string.backup_not_saved))
            }
        }
    }

    /** Reads the backup that was picked, and asks what of it to bring in. */
    private fun readBackup(uri: Uri) {
        showBackupProgress(R.string.backup_reading)
        applicationScope.launch {
            var wrong: NotABackup? = null
            val backup = try {
                backupStore.read(uri)
            } catch (e: NotABackup) {
                wrong = e
                null
            } catch (e: Exception) {
                // Gone since it was picked, or no file to read.
                null
            }
            withContext(Dispatchers.Main.immediate) {
                if (isDestroyed) return@withContext
                doneWithBackupProgress()
                if (backup != null) askWhatToImport(backup) else tell(wrong?.let { messageOf(it) } ?: getString(R.string.backup_unreadable))
            }
        }
    }

    /** Asks what of the backup [backup] to bring in. */
    private fun askWhatToImport(backup: Backup) {
        val history = backup.history
        if (backup.settings == null && history == null && backup.fonts.isEmpty()) {
            tell(getString(R.string.backup_nothing_to_import))
            return
        }
        askWhichParts(
            title = R.string.import_title, hint = R.string.backup_import_hint,
            settings = backup.settings != null, historyCount = history?.size,
            fontSizes = backup.fonts.map { it.size }, fontsTicked = true
        ) { settings, withHistory, withFonts -> importBackup(backup, settings, withHistory, withFonts) }
    }

    /** Brings the chosen parts of the backup into the app: its fonts, then the history, then the settings. */
    private fun importBackup(backup: Backup, settings: Boolean, history: Boolean, fonts: Boolean) {
        showBackupProgress(R.string.backup_importing)
        applicationScope.launch {
            var brought: HistoryStore.Brought? = null
            var fontsStored = 0
            val failed = try {
                if (fonts) fontsStored = backupStore.store(backup.fonts)
                // The file lists the newest first; adding the oldest first keeps it that way.
                if (history) brought = historyStore.bring(backup.history.orEmpty().asReversed())
                false
            } catch (e: Exception) {
                // The database can fail. The settings are not put on the controls then, as
                // imported, and the dialog that says the app is working must not stay for good.
                true
            }
            withContext(Dispatchers.Main.immediate) {
                if (isDestroyed) return@withContext
                doneWithBackupProgress()
                if (failed) {
                    tell(getString(R.string.backup_not_imported))
                    return@withContext
                }
                if (settings) loadStatus(backup.settings!!, withPreview = true)
                tell(importedMessage(settings, brought, if (fonts) fontsStored else null))
            }
        }
    }

    /**
     * A dialog with a box for each part of a backup that there is, for the user to choose what is
     * exported or imported; [chosen] gets the choice. [hint], when it is not 0, is said above the
     * boxes. The fonts are a box when [fontSizes] is not empty, ticked or not as [fontsTicked]
     * says. The boxes are a view of the dialog's own, as a Material dialog shows either its
     * message or its list, never both. Nothing can be confirmed with no part chosen.
     */
    private fun askWhichParts(
        @StringRes title: Int,
        @StringRes hint: Int,
        settings: Boolean,
        historyCount: Int?,
        fontSizes: List<Long>,
        fontsTicked: Boolean,
        chosen: (settings: Boolean, history: Boolean, fonts: Boolean) -> Unit
    ) {
        val view = layoutInflater.inflate(R.layout.dialog_backup_parts, null)
        val said = view.findViewById<TextView>(R.id.backup_parts_hint)
        if (hint == 0) said.visibility = View.GONE else said.visibility = View.VISIBLE.also { said.setText(hint) }
        // Each box, with whether it is the Settings box and whether it is the Fonts box.
        val boxes = ArrayList<Pair<Pair<Boolean, Boolean>, MaterialCheckBox>>()
        if (settings) {
            boxes += (true to false) to view.findViewById<MaterialCheckBox>(R.id.backup_part_settings).apply {
                visibility = View.VISIBLE
                isChecked = true
            }
        }
        if (historyCount != null) {
            boxes += (false to false) to view.findViewById<MaterialCheckBox>(R.id.backup_part_history).apply {
                visibility = View.VISIBLE
                text = getString(R.string.backup_part_history, historyCount)
                isChecked = true
            }
        }
        if (fontSizes.isNotEmpty()) {
            boxes += (false to true) to view.findViewById<MaterialCheckBox>(R.id.backup_part_fonts).apply {
                visibility = View.VISIBLE
                text = getString(R.string.backup_part_fonts, fontSizes.size, Formatter.formatShortFileSize(this@EditorActivity, fontSizes.sum()))
                isChecked = fontsTicked
            }
        }
        var dialog: AlertDialog? = null
        boxes.forEach { (_, box) ->
            box.setOnCheckedChangeListener { _, _ ->
                dialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = boxes.any { it.second.isChecked }
            }
        }
        dialog = MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setView(view)
            .setPositiveButton(title) { _, _ ->
                val choice = boxes.filter { it.second.isChecked }
                chosen(
                    choice.any { it.first.first },
                    choice.any { !it.first.first && !it.first.second },
                    choice.any { it.first.second }
                )
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.show()
    }

    private fun messageOf(notABackup: NotABackup): String = when (notABackup.problem) {
        Problem.NOT_A_BACKUP -> getString(R.string.backup_not_a_backup, getString(R.string.app_name))
        Problem.NEWER -> getString(R.string.backup_newer, getString(R.string.app_name))
        Problem.INVALID -> getString(R.string.backup_invalid, notABackup.where)
        Problem.TOO_LARGE -> getString(R.string.backup_too_large)
        Problem.TOO_LONG_A_LINE -> getString(R.string.backup_long_line)
    }

    /** What the history and the fonts got, and that the settings were replaced, as one line. */
    private fun importedMessage(settings: Boolean, brought: HistoryStore.Brought?, fontsStored: Int?): String {
        val parts = mutableListOf<String>()
        if (settings) parts += getString(R.string.backup_imported_settings)
        if (brought != null) {
            parts += resources.getQuantityString(R.plurals.backup_imported_entries, brought.added, brought.added)
            if (brought.alreadyThere > 0) {
                parts += resources.getQuantityString(R.plurals.backup_entries_already_there, brought.alreadyThere, brought.alreadyThere)
            }
        }
        if (fontsStored != null) {
            parts += resources.getQuantityString(R.plurals.backup_imported_fonts, fontsStored, fontsStored)
        }
        return parts.joinToString(" · ")
    }

    private fun tell(text: CharSequence) {
        Snackbar.make(findViewById(R.id.editor_scroll), text, Snackbar.LENGTH_LONG).show()
    }

    private var backupProgress: AlertDialog? = null

    /** A dialog that cannot be dismissed, saying that the app is working on a backup. */
    private fun showBackupProgress(@StringRes message: Int) {
        val view = layoutInflater.inflate(R.layout.dialog_backup_progress, null)
        view.findViewById<TextView>(R.id.backup_progress_text).setText(message)
        backupProgress = MaterialAlertDialogBuilder(this)
            .setView(view)
            .setCancelable(false)
            .create()
            .also { it.show() }
    }

    private fun doneWithBackupProgress() {
        backupProgress?.dismiss()
        backupProgress = null
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_export -> askWhatToExport()
            R.id.action_import -> openBackupFile.launch(arrayOf("*/*"))
            R.id.action_about -> startActivity(Intent(this, AboutActivity::class.java))
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    override fun onStart() {
        super.onStart()
        textScroller?.resume()
    }

    override fun onStop() {
        // The pass repeats forever. There is no point in animating an invisible editor.
        textScroller?.pause()
        super.onStop()
    }

    override fun onDestroy() {
        textScroller?.close()
        backupProgress?.dismiss()
        super.onDestroy()
    }

    override fun onPause() {
        saveEditorStatus()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("editor_text", editText?.text.toString())
        outState.putInt("font_size", fontSize)
        outState.putString("style", style.id)
        exportChoice?.let { choice -> outState.putBundle("export_choice", Bundle().apply { choice.into(this) }) }
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        // Instance state and view state carry saved values, not user input, so they must
        // not block the stored status that is about to be restored from the database.
        restoreState.withStoredValues {
            super.onRestoreInstanceState(savedInstanceState)
            val editorText =
                savedInstanceState.getString("editor_text", getString(R.string.default_text))
            val savedFontSize = savedInstanceState.getInt("font_size", Defaults.FONT_SIZE)
            editText?.setText(editorText)
            if (preview) editText?.setTextSize(TypedValue.COMPLEX_UNIT_SP, savedFontSize.toFloat())
            // The page is built with every row on it. A style that was on takes its rows away
            // again, and its look goes on the box, before the first frame.
            val savedStyle = savedInstanceState.getString("style")
            if (savedStyle != null) {
                showStyle(DisplayStyle.fromId(savedStyle))
                updateEditorFontColor()
                updateEditorBgColor()
                updateEditorTypeface()
            }
        }
    }


}