package com.github.handewo.neon

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.github.dhaval2404.colorpicker.MaterialColorPickerDialog
import com.github.dhaval2404.colorpicker.model.ColorShape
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

    private fun updateEditorLine() {
        editText?.maxLines = if (verticalMode) maxLine else 1
    }

    private fun updateEditorMode(maxLineLayout: LinearLayout) {
        // Single-line mode draws line breaks as spaces and gives the keyboard no Enter
        // key, so vertical mode has to leave it.
        editText?.setSingleLine(!verticalMode)
        editText?.ellipsize =
            if (verticalMode) TextUtils.TruncateAt.START else TextUtils.TruncateAt.END
        editText?.setHorizontallyScrolling(!verticalMode)
        maxLineLayout.visibility = if (verticalMode) View.VISIBLE else View.GONE
        updateEditorLine()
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


        editText = findViewById<TextInputEditText>(R.id.editor_text)
        editText?.addTextChangedListener(textChangeWatcher)
        val fontSizeSeekBar = findViewById<Slider>(R.id.font_size_seekbar)
        val speedSeekBar = findViewById<Slider>(R.id.speed_seekbar)
        val displayButton = findViewById<Button>(R.id.display_button)
        val fontColorButton = findViewById<Button>(R.id.font_color_button)
        val bgColorButton = findViewById<Button>(R.id.background_color_button)
        val cutoutSwitch = findViewById<SwitchMaterial>(R.id.cutout_switch)
        val verticalSwitch = findViewById<SwitchMaterial>(R.id.vertical_switch)
        val shadowSeekBar = findViewById<Slider>(R.id.shadow_seekbar)
        val maxlineSeekBar = findViewById<Slider>(R.id.maxline_seekbar)
        val maxLineLinear = findViewById<LinearLayout>(R.id.scrolling_maxline)
        val orientationMenu = findViewById<MaterialAutoCompleteTextView>(R.id.orientation_view)
        editorStatusDao = AppDatabase.getDatabase(applicationContext).editorStatusDao()
        // Restore editor status. The restore is never cancelled: it skips only the
        // settings the user has already changed on this instance (see EditorRestoreState).
        lifecycleScope.launch {
            val lastStatus = editorStatusDao.getLastStatus()
            val orientationArray = resources.getStringArray(R.array.orientation_options)
            if (lastStatus != null) {
                val restoredFontSize = lastStatus.fontSize.toFloat()
                    .coerceIn(fontSizeSeekBar.valueFrom, fontSizeSeekBar.valueTo)
                val restoredSpeed = lastStatus.speed.toFloat()
                    .coerceIn(speedSeekBar.valueFrom, speedSeekBar.valueTo)
                val restoredShadow = lastStatus.shadow
                    .coerceIn(shadowSeekBar.valueFrom, shadowSeekBar.valueTo)
                val restoredMaxLine = lastStatus.maxLine.toFloat()
                    .coerceIn(maxlineSeekBar.valueFrom, maxlineSeekBar.valueTo).toInt()
                val restoredOrientation =
                    lastStatus.orientation.coerceIn(0, orientationArray.lastIndex)

                restoreState.withStoredValues {
                    restore(EditorField.TEXT) { editText?.setText(lastStatus.text) }
                    restore(EditorField.FONT_SIZE) {
                        fontSize = restoredFontSize.toInt()
                        editText?.setTextSize(TypedValue.COMPLEX_UNIT_SP, restoredFontSize)
                        fontSizeSeekBar.value = restoredFontSize
                    }
                    restore(EditorField.SPEED) {
                        speed = restoredSpeed.toLong()
                        speedSeekBar.value = restoredSpeed
                    }
                    restore(EditorField.SHADOW) {
                        shadow = restoredShadow
                        shadowSeekBar.value = restoredShadow
                    }
                    restore(EditorField.MAX_LINE) {
                        maxLine = restoredMaxLine
                        maxlineSeekBar.value = restoredMaxLine.toFloat()
                    }
                    restore(EditorField.ORIENTATION) {
                        orientation = restoredOrientation
                        orientationMenu.setText(orientationArray[restoredOrientation], false)
                    }
                    restore(EditorField.CUTOUT) {
                        cutout = lastStatus.cutout
                        cutoutSwitch.isChecked = lastStatus.cutout
                    }
                    restore(EditorField.VERTICAL_MODE) {
                        verticalMode = lastStatus.verticalMode
                        verticalSwitch.isChecked = lastStatus.verticalMode
                    }
                    restore(EditorField.FONT_COLOR) { fontColor = lastStatus.fontColor }
                    restore(EditorField.BG_COLOR) { bgColor = lastStatus.bgColor }
                }
                updateEditorFontColor()
                updateEditorBgColor()
                updateEditorMode(maxLineLinear)
            } else {
                orientationMenu.setText(orientationArray[0], false)
                // First launch: create the row that later saves replace. It runs before the
                // editor is allowed to save, so it can never land on top of a save.
                editorStatusDao.save(currentStatus())
            }
            restoreState.markLoaded()
        }
        val colors = arrayListOf(
            "#ffffff", "#f6e58d", "#FFE7BA", "#ff7979", "#badc58", "#dff9fb",
            "#4CAF50", "#2196F3", "#F44336", "#FF9800", "#FFBB86", "#9E9E9E",
            "#67C23A", "#E6A23C", "#F56C6C", "#A020F0", "#409EFF", "#FFC1C1",
            "#7ed6df", "#e056fd", "#686de0", "#30336b", "#95afc0", "#008B8B",
            "#000000"
        )
        fontColorButton.setOnClickListener {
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
                }
                .show()
        }

        bgColorButton.setOnClickListener {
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
                }
                .show()
        }

        displayButton.setOnClickListener {
            val textToDisplay = editText?.text.toString()
            val intent = Intent(this, DisplayActivity::class.java)
            intent.putExtra("NEON_TEXT", textToDisplay)
            intent.putExtra("FONT_SIZE", fontSize)
            intent.putExtra("FONT_COLOR", fontColor)
            intent.putExtra("BG_COLOR", bgColor)
            intent.putExtra("SPEED", speed)
            intent.putExtra("CUTOUT", cutout)
            intent.putExtra("SHADOW", shadow)
            intent.putExtra("ORIENTATION", orientation)
            intent.putExtra("VERTICAL_MODE", verticalMode)
            intent.putExtra("MAX_LINE", maxLine)
            startActivity(intent)
        }

        cutoutSwitch.setOnCheckedChangeListener { _, isChecked ->
            restoreState.onEdited(EditorField.CUTOUT)
            cutout = isChecked
        }

        verticalSwitch.setOnCheckedChangeListener { _, isChecked ->
            restoreState.onEdited(EditorField.VERTICAL_MODE)
            verticalMode = isChecked
            updateEditorMode(maxLineLinear)
        }

        fontSizeSeekBar.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                restoreState.onEdited(EditorField.FONT_SIZE)
                fontSize = value.toInt()
                editText?.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSize.toFloat())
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
                editText?.setShadowLayer(
                    shadow,
                    0f,
                    0f,
                    fontColor
                )
            }
        }
        maxlineSeekBar.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                restoreState.onEdited(EditorField.MAX_LINE)
                maxLine = value.toInt()
                updateEditorLine()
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