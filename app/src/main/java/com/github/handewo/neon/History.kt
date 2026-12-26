package com.github.handewo.neon

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The most entries the history keeps. Adding one beyond that drops the oldest. */
const val HISTORY_CAPACITY = 100

/** A configuration that was put on display, kept so that it can be shown again. */
@Entity(tableName = "history")
data class HistoryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val fontSize: Int,
    val fontColor: Int,
    val speed: Long,
    val bgColor: Int,
    val cutout: Boolean,
    val shadow: Float,
    val orientation: Int,
    val verticalMode: Boolean,
    /** Whether the text scrolled even where it would have fit the screen. */
    val forceScroll: Boolean = false,
    /**
     * Whether the text walked the other way: a line in from the left instead of the right, and a
     * vertical text down from the top instead of up from the bottom.
     */
    val reverse: Boolean = false,
    /**
     * The id of the font file the text was drawn in (see [FontStore]), or null for the phone's
     * own font.
     */
    val font: String? = null,
    /** Whether the text was drawn bold, and whether italic: either, both or neither. */
    val bold: Boolean = false,
    val italic: Boolean = false,
    /** The look the text was shown in, as [DisplayStyle] names it. */
    val style: String = DisplayStyle.PLAIN.id,
    /** The size of the dots where the style has any, from [DotMath.SMALLEST] to [DotMath.LEVELS]. */
    val pixelSize: Int = DotMath.SMALLEST,
    /**
     * Whether the user saved this configuration to keep it for good. It is shown at the top of
     * the history, and neither the history's limit nor clearing it takes it.
     */
    val saved: Boolean = false,
    /**
     * No longer used: the "Max line number" setting is gone, and the number of lines comes
     * from the text. The column stays in the database, so the entity has to have the field.
     */
    val maxLine: Int = OLD_MAX_LINE,
    /** When it was put on display, in milliseconds since the epoch. */
    val shownAt: Long = System.currentTimeMillis()
) {
    /**
     * Whether both entries show the same text in the same style, the font included. When they
     * were shown, and with what id, does not count, nor whether one is saved, nor the gone
     * "Max line number" setting.
     */
    fun showsTheSameAs(other: HistoryEntry): Boolean =
        text == other.text &&
            fontSize == other.fontSize &&
            fontColor == other.fontColor &&
            speed == other.speed &&
            bgColor == other.bgColor &&
            cutout == other.cutout &&
            shadow == other.shadow &&
            orientation == other.orientation &&
            verticalMode == other.verticalMode &&
            forceScroll == other.forceScroll &&
            reverse == other.reverse &&
            font == other.font &&
            bold == other.bold &&
            italic == other.italic &&
            style == other.style &&
            pixelSize == other.pixelSize
}

/** The editor's configuration of this entry. */
fun HistoryEntry.toStatus() = EditorStatus(
    id = 1,
    text = text,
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
    font = font,
    bold = bold,
    italic = italic,
    style = style,
    pixelSize = pixelSize
)

/** The history's copy of an editor configuration. */
fun EditorStatus.toHistoryEntry() = HistoryEntry(
    text = text,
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
    font = font,
    bold = bold,
    italic = italic,
    style = style,
    pixelSize = pixelSize
)

@Dao
interface HistoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(entry: HistoryEntry)

    /** The newest entries first. */
    @Query("SELECT * FROM history ORDER BY id DESC LIMIT :count")
    suspend fun newest(count: Int): List<HistoryEntry>

    /** Every entry, the newest first. */
    @Query("SELECT * FROM history ORDER BY id DESC")
    suspend fun all(): List<HistoryEntry>

    /** Every entry as the history screen lists them: what is saved, the newest first, then the rest, the newest first. */
    @Query("SELECT * FROM history ORDER BY saved DESC, id DESC")
    suspend fun listed(): List<HistoryEntry>

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun delete(id: Long)

    /** Clears the history. What is saved is kept, as the user saved it for good. */
    @Query("DELETE FROM history WHERE saved = 0")
    suspend fun clear()

    /** Drops every entry that is not saved but the newest [capacity] of them. */
    @Query("DELETE FROM history WHERE saved = 0 AND id NOT IN (SELECT id FROM history WHERE saved = 0 ORDER BY id DESC LIMIT :capacity)")
    suspend fun keepNewest(capacity: Int)

    /** Saves the entry, or stops keeping it for good. */
    @Query("UPDATE history SET saved = :saved WHERE id = :id")
    suspend fun markSaved(id: Long, saved: Boolean)

    /** The ids of the fonts that entries are drawn in. */
    @Query("SELECT DISTINCT font FROM history WHERE font IS NOT NULL")
    suspend fun fontIds(): List<String>
}

/**
 * Keeps configurations in the history: never two alike in a row, and never more than
 * [HISTORY_CAPACITY] that are not saved. A configuration the user saved is kept for good, at
 * the top of the history. It also keeps the font files that the history and the editor use,
 * and has the others deleted.
 */
class HistoryStore(
    private val dao: HistoryDao,
    private val editorStatusDao: EditorStatusDao,
    private val fonts: FontStore
) {

    // Display can be pressed again before the previous entry has been written, and a font can
    // be changed while that is still going on. One at a time keeps the files with the entries.
    private val changing = Mutex()

    /** Keeps [status], unless the newest entry already shows the same. */
    suspend fun add(status: EditorStatus) = changing.withLock {
        val entry = status.toHistoryEntry()
        val newest = dao.newest(1).firstOrNull()
        if (newest == null || !newest.showsTheSameAs(entry)) {
            dao.add(entry)
            dao.keepNewest(HISTORY_CAPACITY)
        }
        deleteUnusedFonts(status.font)
    }

    suspend fun delete(id: Long) = changing.withLock {
        dao.delete(id)
        deleteUnusedFonts(null)
    }

    suspend fun clear() = changing.withLock {
        dao.clear()
        deleteUnusedFonts(null)
    }

    /** Every entry, the newest first. */
    suspend fun all(): List<HistoryEntry> = dao.all()

    /** Every entry as the history screen lists them: what is saved, the newest first, then the rest. */
    suspend fun list(): List<HistoryEntry> = dao.listed()

    /**
     * Keeps [status] for good: the user saved it. One that is saved already is not saved
     * twice, and one the history holds is saved where it is, not added again. Returns whether
     * it is saved now, and false when it was saved already.
     */
    suspend fun keep(status: EditorStatus): Boolean = changing.withLock {
        val wanted = status.toHistoryEntry().copy(saved = true)
        val there = dao.all().firstOrNull { it.showsTheSameAs(wanted) }
        when {
            there == null -> dao.add(wanted)
            there.saved -> return@withLock false
            else -> dao.markSaved(there.id, true)
        }
        deleteUnusedFonts(null)
        true
    }

    /**
     * Saves the entry [id] for good, or stops keeping it. An entry that is no longer saved is
     * the history's again, where it was: the history keeps only the newest [HISTORY_CAPACITY].
     */
    suspend fun setSaved(id: Long, saved: Boolean) = changing.withLock {
        dao.markSaved(id, saved)
        dao.keepNewest(HISTORY_CAPACITY)
    }

    /** What bringing entries in from a backup did. */
    class Brought(val added: Int, val alreadyThere: Int)

    /**
     * Adds every entry of [entries] that the history does not hold yet, in the order given, so
     * give the oldest first. An entry the history holds anywhere is left where it is, and
     * counted; it is saved when the one in the file is, as a backup is to bring back what the
     * user saved.
     */
    suspend fun bring(entries: List<HistoryEntry>): Brought = changing.withLock {
        val known = HashMap<EditorStatus, HistoryEntry>()
        dao.all().forEach { known[it.toStatus()] = it }
        var added = 0
        var alreadyThere = 0
        for (entry in entries) {
            val there = known[entry.toStatus()]
            if (there == null) {
                val fresh = entry.copy(id = 0, shownAt = System.currentTimeMillis())
                dao.add(fresh)
                known[entry.toStatus()] = fresh
                added++
            } else {
                if (entry.saved && !there.saved) dao.markSaved(there.id, true)
                alreadyThere++
            }
        }
        if (added > 0) dao.keepNewest(HISTORY_CAPACITY)
        deleteUnusedFonts(null)
        Brought(added, alreadyThere)
    }

    /** To call once the editor draws with another font: the one before may be used by nothing. */
    suspend fun fontChanged(editorFont: String?) = changing.withLock { deleteUnusedFonts(editorFont) }

    /**
     * Has every font file deleted that neither an entry nor the editor uses. The editor's font
     * is [editorFont], as the editor has it now, when it is known; else as it was last saved.
     */
    private suspend fun deleteUnusedFonts(editorFont: String?) {
        val used = dao.fontIds().toMutableSet()
        if (editorFont != null) used += editorFont
        editorStatusDao.getLastStatus()?.font?.let { used += it }
        withContext(Dispatchers.IO) { fonts.prune(used) }
    }
}

/** How a history entry is drawn in the history list. Pure, so that it can be unit-tested. */
object HistoryStyle {
    /** The text size every entry is drawn at, in sp. An entry's own font size is not shown. */
    const val TEXT_SIZE_SP = 24f

    /** The most lines an entry is drawn on. */
    const val MAX_LINES = 3

    /**
     * The lines an entry is drawn on: one, or for a vertical entry, whose text is seen
     * several lines at a time on the display, up to [MAX_LINES].
     */
    fun lines(entry: HistoryEntry): Int = if (entry.verticalMode) MAX_LINES else 1

    /**
     * An entry's glow, in pixels, when its text is drawn [listTextSizePx] pixels tall. The
     * glow was chosen for a text [entryTextSizePx] pixels tall, so it shrinks with the text.
     */
    fun glowRadius(entry: HistoryEntry, listTextSizePx: Float, entryTextSizePx: Float): Float =
        if (entryTextSizePx <= 0f || entry.shadow <= 0f || listTextSizePx <= 0f) {
            0f
        } else {
            entry.shadow * (listTextSizePx / entryTextSizePx)
        }
}
