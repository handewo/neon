package com.github.handewo.neon

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.github.dhaval2404.colorpicker.MaterialColorPickerDialog
import com.github.dhaval2404.colorpicker.model.ColorShape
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
    private lateinit var maxlineSeekBar: Slider
    private lateinit var cutoutSwitch: SwitchMaterial
    private lateinit var verticalSwitch: SwitchMaterial
    private lateinit var orientationMenu: MaterialAutoCompleteTextView
    private lateinit var maxLineLinear: LinearLayout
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
    private var shadow = 30f
    private var orientation = 0
    private var maxLine = 3


    private fun updateEditorFontColor() {
        editText?.setTextColor(fontColor)
        editText?.setShadowLayer(
            shadow,
            0f,
            0f,
            fontColor
        )
    }

    private fun updateEditorBgColor() {
        editText?.setBackgroundColor(bgColor)
    }

    private fun updateEditorMode(maxLineLayout: LinearLayout) {
        // Single-line mode draws line breaks as spaces and gives the keyboard no Enter
        // key, so vertical mode has to leave it. It also decides how many lines the box may
        // have, so the text scroller, which owns that, has to lay the text out again.
        editText?.setSingleLine(!verticalMode)
        editText?.setHorizontallyScrolling(!verticalMode)
        maxLineLayout.visibility = if (verticalMode) View.VISIBLE else View.GONE
        textScroller?.refresh()
    }

    /** Keeps the scrolling of the text box in step with the settings. */
    private fun updateScroller() {
        val scroller = textScroller ?: return
        scroller.speed = speed
        scroller.vertical = verticalMode
        scroller.maxLines = maxLine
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
        editText?.setTextSize(TypedValue.COMPLEX_UNIT_SP, value)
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

    private fun showMaxLine(value: Int) {
        maxLine = value
        maxlineSeekBar.value = value.toFloat()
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
            showMaxLine(withinSlider(status.maxLine, maxlineSeekBar).toInt())
            showOrientation(status.orientation)
            showCutout(status.cutout)
            showVerticalMode(status.verticalMode)
            fontColor = status.fontColor
            bgColor = status.bgColor
        }
        updateEditorFontColor()
        updateEditorBgColor()
        updateEditorMode(maxLineLinear)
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
        maxLine = maxLine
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
        shadowSeekBar = findViewById(R.id.shadow_seekbar)
        maxlineSeekBar = findViewById(R.id.maxline_seekbar)
        maxLineLinear = findViewById(R.id.scrolling_maxline)
        orientationMenu = findViewById(R.id.orientation_view)
        val database = AppDatabase.getDatabase(applicationContext)
        editorStatusDao = database.editorStatusDao()
        historyStore = HistoryStore(database.historyDao())
        // Out of the text box, its text is a live preview of the scrolling; inside it, the
        // box is an ordinary editor.
        editText?.let { editor ->
            val scroller = TextScroller(editor)
            textScroller = scroller
            editor.onFocusChangeListener = View.OnFocusChangeListener { _, hasFocus ->
                scroller.active = !hasFocus
            }
            scroller.active = !editor.hasFocus()
        }
        // Restore editor status. The restore is never cancelled: it skips only the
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
                    restore(EditorField.MAX_LINE) {
                        showMaxLine(withinSlider(lastStatus.maxLine, maxlineSeekBar).toInt())
                    }
                    restore(EditorField.ORIENTATION) { showOrientation(lastStatus.orientation) }
                    restore(EditorField.CUTOUT) { showCutout(lastStatus.cutout) }
                    restore(EditorField.VERTICAL_MODE) { showVerticalMode(lastStatus.verticalMode) }
                    restore(EditorField.FONT_COLOR) { fontColor = lastStatus.fontColor }
                    restore(EditorField.BG_COLOR) { bgColor = lastStatus.bgColor }
                }
                updateEditorFontColor()
                updateEditorBgColor()
                updateEditorMode(maxLineLinear)
            } else {
                showOrientation(0)
                // First launch: create the row that later saves replace. It runs before the
                // editor is allowed to save, so it can never land on top of a save.
                editorStatusDao.save(currentStatus())
            }
            restoreState.markLoaded()
            updateScroller()
        }
        val colors = arrayListOf(
            "#ffffff", "#f6e58d", "#FFE7BA", "#ff7979", "#badc58", "#dff9fb",
            "#4CAF50", "#2196F3", "#F44336", "#FF9800", "#FFBB86", "#9E9E9E",
            "#67C23A", "#E6A23C", "#F56C6C", "#A020F0", "#409EFF", "#FFC1C1",
            "#7ed6df", "#e056fd", "#686de0", "#30336b", "#95afc0", "#008B8B",
            "#000000"
        )
        fontColorButton.setOnClickListener {
            releaseTextFocus()
            MaterialColorPickerDialog.Builder(this)
                .setTitle(getString(R.string.font_color))
                .setColorShape(ColorShape.SQAURE)
                .setColors(colors)
                .setDefaultColor(0xFF000000.toInt())
                .setColorListener { color, _ ->
                    // Handle Color Selection
                    restoreState.onEdited(EditorField.FONT_COLOR)
                    fontColor = color
                    updateEditorFontColor()
                    updateScroller()
                }
                .show()
        }

        bgColorButton.setOnClickListener {
            releaseTextFocus()
            MaterialColorPickerDialog.Builder(this)
                .setTitle(getString(R.string.background_color))
                .setColorShape(ColorShape.SQAURE)
                .setColors(colors)
                .setDefaultColor(0xFFFFFFFF.toInt())
                .setColorListener { color, _ ->
                    // Handle Color Selection
                    restoreState.onEdited(EditorField.BG_COLOR)
                    bgColor = color
                    updateEditorBgColor()
                    updateScroller()
                }
                .show()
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
            updateEditorMode(maxLineLinear)
            updateScroller()
        }

        fontSizeSeekBar.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                restoreState.onEdited(EditorField.FONT_SIZE)
                fontSize = value.toInt()
                editText?.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSize.toFloat())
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
        maxlineSeekBar.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                restoreState.onEdited(EditorField.MAX_LINE)
                maxLine = value.toInt()
                updateScroller()
            }
        }
        maxlineSeekBar.setLabelFormatter { value: Float ->
            val format = NumberFormat.getNumberInstance()
            format.roundingMode = RoundingMode.DOWN
            format.maximumFractionDigits = 0
            format.format(value.toDouble())
        }
        orientationMenu.setOnItemClickListener { _, _, position, _ ->
            restoreState.onEdited(EditorField.ORIENTATION)
            orientation = position
        }

        // Changing a setting shows the scrolling, so each of these starts by leaving the box.
        listOf(fontSizeSeekBar, speedSeekBar, shadowSeekBar, maxlineSeekBar, cutoutSwitch, verticalSwitch)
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
            editText?.setTextSize(TypedValue.COMPLEX_UNIT_SP, savedFontSize.toFloat())
        }
    }


}