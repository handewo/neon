package com.github.handewo.neon

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.text.method.SingleLineTransformationMethod
import android.util.TypedValue
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textview.MaterialTextView
import kotlinx.coroutines.launch

/**
 * Lists the configurations that were put on display, the newest first, each drawn in its
 * own style but at one font size. Tapping an entry brings it back into the editor.
 */
class HistoryActivity : AppCompatActivity() {

    private lateinit var historyDao: HistoryDao
    private lateinit var list: LinearLayout
    private lateinit var empty: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        historyDao = AppDatabase.getDatabase(applicationContext).historyDao()
        list = findViewById(R.id.history_list)
        empty = findViewById(R.id.history_empty)
        show()
    }

    /** Draws every entry. Run again after any change. */
    private fun show() {
        lifecycleScope.launch {
            val entries = historyDao.all()
            list.removeAllViews()
            for (entry in entries) list.addView(entryView(entry))
            empty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun entryView(entry: HistoryEntry): View {
        val row = layoutInflater.inflate(R.layout.history_item, list, false)
        row.setOnClickListener {
            setResult(RESULT_OK, Intent().apply { putStatus(entry.toStatus()) })
            finish()
        }
        row.findViewById<View>(R.id.history_item_delete).setOnClickListener { confirmDeleting(entry) }

        val text = row.findViewById<MaterialTextView>(R.id.history_item_text)
        val metrics = resources.displayMetrics
        val listTextSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, HistoryStyle.TEXT_SIZE_SP, metrics)
        val ownTextSize =
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, entry.fontSize.toFloat(), metrics)
        val lines = HistoryStyle.lines(entry)
        text.setTextSize(TypedValue.COMPLEX_UNIT_PX, listTextSize)
        text.setTextColor(entry.fontColor)
        text.setShadowLayer(HistoryStyle.glowRadius(entry, listTextSize, ownTextSize), 0f, 0f, entry.fontColor)
        text.maxLines = lines
        text.ellipsize = TextUtils.TruncateAt.END
        // One long line, as on the display, where line breaks are shown as spaces.
        text.setHorizontallyScrolling(lines == 1)
        text.transformationMethod =
            if (lines == 1) SingleLineTransformationMethod.getInstance() else null
        text.text = entry.text
        text.background = box(entry.bgColor)
        row.findViewById<TextView>(R.id.history_item_caption).text = caption(entry)
        return row
    }

    /**
     * The entry's background as a rounded box with a thin outline, so that an entry whose
     * colour comes close to the page still stands out.
     */
    private fun box(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(8f)
        setStroke(dp(1f).toInt(), MaterialColors.getColor(window.decorView, com.google.android.material.R.attr.colorOutline))
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    /** The settings a still row cannot show: font size, speed and the display settings. */
    private fun caption(entry: HistoryEntry): String {
        val parts = mutableListOf(getString(R.string.history_caption, entry.fontSize, entry.speed))
        val lines = entry.maxLine.coerceAtLeast(1)
        if (entry.verticalMode) {
            parts += resources.getQuantityString(R.plurals.history_caption_vertical, lines, lines)
        }
        val orientationLabels = resources.getStringArray(R.array.orientation_options)
        if (entry.orientation in 1..orientationLabels.lastIndex) parts += orientationLabels[entry.orientation]
        if (entry.cutout) parts += getString(R.string.history_caption_cutout)
        return parts.joinToString(" · ")
    }

    private fun confirmDeleting(entry: HistoryEntry) {
        MaterialAlertDialogBuilder(this)
            .setMessage(R.string.history_delete_title)
            .setPositiveButton(R.string.history_delete_confirm) { _, _ ->
                lifecycleScope.launch {
                    historyDao.delete(entry.id)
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
                    historyDao.clear()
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
