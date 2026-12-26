package com.github.handewo.neon

import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.text.TextUtils
import android.text.method.SingleLineTransformationMethod
import android.util.TypedValue
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.content.res.ColorStateList
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/**
 * Lists the configurations that were put on display, the newest first, each drawn in its
 * own style but at one font size, with what the user saved at the top. Tapping an entry
 * brings it back into the editor; its star saves it for good, or stops keeping it.
 */
class HistoryActivity : AppCompatActivity() {

    private lateinit var historyDao: HistoryDao
    private lateinit var historyStore: HistoryStore
    private lateinit var fonts: FontStore
    private lateinit var list: LinearLayout
    private lateinit var empty: View
    /** The width of the display's dots on this screen at the size [level], which a row of a dot-matrix style may have. */
    private fun dotPitch(level: Int) = DotMath.pitch(resources.displayMetrics.density, level)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        val database = AppDatabase.getDatabase(applicationContext)
        historyDao = database.historyDao()
        fonts = FontStore(applicationContext)
        historyStore = HistoryStore(historyDao, database.editorStatusDao(), fonts)
        list = findViewById(R.id.history_list)
        empty = findViewById(R.id.history_empty)
        show()
    }

    /** Draws every entry, what is saved at the top. Run again after any change. */
    private fun show() {
        lifecycleScope.launch {
            val entries = historyStore.list()
            val saved = entries.filter { it.saved }
            val shown = entries.filterNot { it.saved }
            list.removeAllViews()
            if (saved.isNotEmpty()) {
                list.addView(heading(R.string.history_saved_section))
                for (entry in saved) list.addView(entryView(entry))
            }
            if (shown.isNotEmpty()) {
                list.addView(heading(R.string.history_title))
                for (entry in shown) list.addView(entryView(entry))
            }
            empty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    /** The name of a part of the list above it. */
    private fun heading(name: Int): View =
        (layoutInflater.inflate(R.layout.history_section, list, false) as TextView).apply { setText(name) }

    private fun entryView(entry: HistoryEntry): View {
        val row = layoutInflater.inflate(R.layout.history_item, list, false)
        row.setOnClickListener {
            setResult(RESULT_OK, Intent().apply { putStatus(entry.toStatus()) })
            finish()
        }
        // A full star for what is saved: tapping it saves the entry for good, or stops keeping it.
        val star = row.findViewById<ImageButton>(R.id.history_item_save)
        star.setImageResource(if (entry.saved) R.drawable.ic_star else R.drawable.ic_star_outline)
        star.contentDescription = getString(if (entry.saved) R.string.history_unsave_entry else R.string.history_save_entry)
        star.imageTintList = ColorStateList.valueOf(
            MaterialColors.getColor(star, if (entry.saved) com.google.android.material.R.attr.colorPrimary else android.R.attr.colorControlNormal)
        )
        star.setOnClickListener {
            lifecycleScope.launch {
                historyStore.setSaved(entry.id, !entry.saved)
                show()
            }
        }
        row.findViewById<View>(R.id.history_item_delete).setOnClickListener { confirmDeleting(entry) }

        val text = row.findViewById<DotMatrixTextView>(R.id.history_item_text)
        val metrics = resources.displayMetrics
        val listTextSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, HistoryStyle.TEXT_SIZE_SP, metrics)
        val ownTextSize =
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, entry.fontSize.toFloat(), metrics)
        val lines = HistoryStyle.lines(entry)
        // What the entry is drawn with: its own settings, or what its style fixes in their place.
        val look = entry.look()
        val screen = look.screen
        text.setTextSize(TypedValue.COMPLEX_UNIT_PX, listTextSize)
        // Each entry is drawn in its own font and style; a font whose file is gone is the phone's.
        text.setTypeface(fonts.typeface(look.font) ?: Typeface.DEFAULT, textStyle(look.bold, look.italic))
        text.setTextColor(look.fontColor)
        // An entry in a dot-matrix style has no glow to show.
        text.setShadowLayer(
            if (screen == null) HistoryStyle.glowRadius(entry, listTextSize, ownTextSize) else 0f,
            0f,
            0f,
            look.fontColor
        )
        text.maxLines = lines
        text.ellipsize = TextUtils.TruncateAt.END
        // One long line, as on the display, where line breaks are shown as spaces.
        text.setHorizontallyScrolling(lines == 1)
        text.transformationMethod =
            if (lines == 1) SingleLineTransformationMethod.getInstance() else null
        text.text = entry.text
        if (screen == null) {
            text.background = box(look.bgColor)
        } else {
            // An entry in a dot-matrix style is a small screen of it: the text is the dots of a
            // grid that fills the box, which has square corners, as a screen has. The text is small
            // here, so the dots are the display's only where eighteen of them cover a line of it:
            // fewer, and the text cannot be read.
            val pitch = DotMath.pitchForText(text.lineHeight, dotPitch(entry.pixelSize))
            text.dots.pitch = pitch
            text.dots.screen = screen
            text.background = LayerDrawable(arrayOf(DotGridDrawable(screen, pitch), outline()))
        }
        row.findViewById<TextView>(R.id.history_item_caption).text = caption(entry)
        return row
    }

    /**
     * The entry's background as a rounded box with a thin outline, so that an entry whose
     * color comes close to the page still stands out.
     */
    private fun box(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(8f)
        setStroke(dp(1f).toInt(), MaterialColors.getColor(window.decorView, com.google.android.material.R.attr.colorOutline))
    }

    /** The same thin outline as [box] has, around a screen of a style that is there already. */
    private fun outline() = GradientDrawable().apply {
        setColor(0)
        setStroke(dp(1f).toInt(), MaterialColors.getColor(window.decorView, com.google.android.material.R.attr.colorOutline))
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    /** The settings a still row cannot show: font size, speed and the display settings, and the style of the screen. */
    private fun caption(entry: HistoryEntry): String {
        val parts = mutableListOf(getString(R.string.history_caption, entry.fontSize, entry.speed))
        val style = DisplayStyle.fromId(entry.style)
        if (style != DisplayStyle.PLAIN) parts += getString(style.nameRes)
        if (entry.verticalMode) parts += getString(R.string.history_caption_vertical)
        if (entry.forceScroll) parts += getString(R.string.history_caption_force_scroll)
        if (entry.reverse) parts += getString(R.string.history_caption_reverse)
        val orientationLabels = resources.getStringArray(R.array.orientation_options)
        if (entry.orientation in 1..orientationLabels.lastIndex) parts += orientationLabels[entry.orientation]
        if (entry.cutout) parts += getString(R.string.history_caption_cutout)
        return parts.joinToString(" · ")
    }

    private fun confirmDeleting(entry: HistoryEntry) {
        MaterialAlertDialogBuilder(this)
            .setMessage(if (entry.saved) R.string.history_delete_saved_title else R.string.history_delete_title)
            .setPositiveButton(R.string.history_delete_confirm) { _, _ ->
                lifecycleScope.launch {
                    // Deleting can leave a font used by nothing.
                    historyStore.delete(entry.id)
                    show()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmClearing() {
        MaterialAlertDialogBuilder(this)
            .setMessage(R.string.history_clear_title)
            .setPositiveButton(R.string.history_clear_confirm) { _, _ ->
                lifecycleScope.launch {
                    historyStore.clear()
                    show()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.history_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finish()
            R.id.action_clear_history -> confirmClearing()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }
}
