package com.github.handewo.neon

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.slider.Slider
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.launch
import java.math.RoundingMode
import java.text.NumberFormat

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

    private var fontSize = 60 // Initial font size
    private var editText: TextInputEditText? = null
    private var textScroller: TextScroller? = null
    private lateinit var fontSizeSeekBar: Slider
    private lateinit var speedSeekBar: Slider
    private lateinit var shadowSeekBar: Slider
    private lateinit var cutoutSwitch: SwitchMaterial
    private lateinit var verticalSwitch: SwitchMaterial
    private lateinit var forceScrollSwitch: SwitchMaterial
    private lateinit var previewSwitch: SwitchMaterial
    private lateinit var orientationMenu: MaterialAutoCompleteTextView
    private lateinit var historyStore: HistoryStore

    /** Opens the history; an entry picked there is put on the controls. */
    private val openHistory = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val status = result.data?.getStatus()
        if (result.resultCode == RESULT_OK && status != null) loadStatus(status)
    }
    private var fontColor = 0xFF000000.toInt()
    private var bgColor = 0xFFFFFFFF.toInt()
    private var speed: Long = 200
    private var cutout: Boolean = false
    private var verticalMode: Boolean = false
    private var forceScroll: Boolean = false
    /** Whether the text box is the display's preview, or a plain editor at a comfortable size. */
    private var preview: Boolean = true
    /** How the text box looks as a plain editor, read from it before the preview's colors go on. */
    private lateinit var editorTextColors: ColorStateList
    private var editorBackground: Drawable? = null
    private var shadow = 30f
    private var orientation = 0


    /** The display's color and glow go on the text box only while it is the preview. */
    private fun updateEditorFontColor() {
        if (!preview) return
        editText?.setTextColor(fontColor)
        editText?.setShadowLayer(
            shadow,
            0f,
            0f,
            fontColor
        )
    }

    private fun updateEditorBgColor() {
        if (!preview) return
        editText?.setBackgroundColor(bgColor)
    }

    /** The display's font size goes on the text box only while it is the preview. */
    private fun updateEditorTextSize() {
        if (preview) editText?.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSize.toFloat())
    }

    private fun updateEditorMode() {
        // Single-line mode draws line breaks as spaces and gives the keyboard no Enter
        // key, so vertical mode has to leave it. It also decides how many lines the box may
        // have, so the text scroller, which owns that, has to lay the text out again.
        editText?.setSingleLine(!verticalMode)
        editText?.setHorizontallyScrolling(!verticalMode)
        textScroller?.refresh()
    }

    /** Keeps the text box's preview in step with the settings. */
    private fun updateScroller() {
        val scroller = textScroller ?: return
        scroller.speed = speed
        scroller.vertical = verticalMode
        scroller.forceScroll = forceScroll
        // The box shows the scrolling while it is the preview and is not being edited in.
        scroller.active = preview && editText?.hasFocus() != true
    }

    /**
     * Puts the preview switch's state on the text box: the display's size, colors and scrolling,
     * or a plain editor. Long texts are typed more easily in the latter, whatever the font size
     * the display will use.
     */
    private fun showPreview(value: Boolean) {
        preview = value
        previewSwitch.isChecked = value
        if (value) {
            updateEditorTextSize()
            updateEditorFontColor()
            updateEditorBgColor()
        } else {
            editText?.let { editor ->
                editor.setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.editor_text_size))
                editor.setTextColor(editorTextColors)
                // A shadow of no radius is no glow.
                editor.setShadowLayer(0f, 0f, 0f, 0)
                editor.background = editorBackground
            }
        }
        updateScroller()
    }

    /** Leaves the text box: the keyboard goes away, and the box shows the scrolling instead. */
    private fun releaseTextFocus() {
        val editor = editText ?: return
        if (editor.hasFocus()) editor.clearFocus()
        WindowCompat.getInsetsController(window, editor)?.hide(WindowInsetsCompat.Type.ime())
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

    /** A stored value is limited to what its slider can show. */
    private fun withinSlider(value: Int, slider: Slider): Float =
        value.toFloat().coerceIn(slider.valueFrom, slider.valueTo)

    private fun withinSlider(value: Long, slider: Slider): Float =
        value.toFloat().coerceIn(slider.valueFrom, slider.valueTo)

    private fun withinSlider(value: Float, slider: Slider): Float =
        value.coerceIn(slider.valueFrom, slider.valueTo)

    /**
     * Puts a configuration on every control, as if the user had chosen it: this is what
     * picking an entry in the history does.
     */
    private fun loadStatus(status: EditorStatus) {
        // A configuration asked for outranks anything a restore still in flight might apply.
        EditorField.values().forEach(restoreState::onEdited)
        restoreState.withStoredValues {
            showText(status.text)
            showFontSize(withinSlider(status.fontSize, fontSizeSeekBar))
            showSpeed(withinSlider(status.speed, speedSeekBar).toLong())
            showShadow(withinSlider(status.shadow, shadowSeekBar))
            showOrientation(status.orientation)
            showCutout(status.cutout)
            showVerticalMode(status.verticalMode)
            showForceScroll(status.forceScroll)
            fontColor = status.fontColor
            bgColor = status.bgColor
        }
        updateEditorFontColor()
        updateEditorBgColor()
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
        preview = preview
    )

    private fun saveEditorStatus() {
        // Saving before the stored status has been read would overwrite it with defaults.
        if (!restoreState.isLoaded || !::editorStatusDao.isInitialized) return
        val editorStatus = currentStatus()
        applicationScope.launch {
            editorStatusDao.save(editorStatus)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_editor)

        // Keep the cursor out of the text box until it is tapped, so that the box starts out
        // as the live preview. A ScrollView offers focus to its content first, hence this.
        findViewById<View>(R.id.editor_scroll).requestFocus()

        editText = findViewById<TextInputEditText>(R.id.editor_text)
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
        shadowSeekBar = findViewById(R.id.shadow_seekbar)
        orientationMenu = findViewById(R.id.orientation_view)
        val database = AppDatabase.getDatabase(applicationContext)
        editorStatusDao = database.editorStatusDao()
        historyStore = HistoryStore(database.historyDao())
        // What the box looks like as a plain editor, before the preview's colors go on it.
        editText?.let { editor ->
            editorTextColors = editor.textColors ?: ColorStateList.valueOf(editor.currentTextColor)
            editorBackground = editor.background
        }
        // Out of the text box and while "Live preview" is on, its text is a live preview of the
        // display: in its size, its colors and its scrolling. Inside it, the box is an ordinary
        // editor. With the preview off, it is one at a comfortable size, whatever the font size
        // the display will use.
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
        updateScroller()
        // Restore editor status. The restore is never canceled: it skips only the
        // settings the user has already changed on this instance (see EditorRestoreState).
        lifecycleScope.launch {
            val lastStatus = editorStatusDao.getLastStatus()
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
                    restore(EditorField.PREVIEW) { showPreview(lastStatus.preview) }
                    restore(EditorField.FONT_COLOR) { fontColor = lastStatus.fontColor }
                    restore(EditorField.BG_COLOR) { bgColor = lastStatus.bgColor }
                }
                updateEditorFontColor()
                updateEditorBgColor()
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

        // Next to Display: what went on display before comes back from here.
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
        orientationMenu.setOnItemClickListener { _, _, position, _ ->
            restoreState.onEdited(EditorField.ORIENTATION)
            orientation = position
        }

        // Touching a setting shows the scrolling, so each of these starts by leaving the box. The
        // Live preview switch is handled where it is bound.
        listOf(
            fontSizeSeekBar,
            speedSeekBar,
            shadowSeekBar,
            cutoutSwitch,
            verticalSwitch,
            forceScrollSwitch
        )
            .forEach { leaveTextBoxOnTouch(it) }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.editor_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.action_about) {
            startActivity(Intent(this, AboutActivity::class.java))
            return true
        }
        return super.onOptionsItemSelected(item)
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
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        // Instance state and view state carry saved values, not user input, so they must
        // not block the stored status that is about to be restored from the database.
        restoreState.withStoredValues {
            super.onRestoreInstanceState(savedInstanceState)
            val editorText =
                savedInstanceState.getString("editor_text", getString(R.string.default_text))
            val savedFontSize = savedInstanceState.getInt("font_size", 60)
            editText?.setText(editorText)
            if (preview) editText?.setTextSize(TypedValue.COMPLEX_UNIT_SP, savedFontSize.toFloat())
        }
    }


}