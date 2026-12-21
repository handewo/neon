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
     * The id of the font file the text was drawn in (see [FontStore]), or null for the phone's
     * own font.
     */
    val font: String? = null,
    /** Whether the text was drawn bold, and whether italic: either, both or neither. */
    val bold: Boolean = false,
    val italic: Boolean = false,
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
     * were shown, and with what id, does not count, nor the gone "Max line number" setting.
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
            font == other.font &&
            bold == other.bold &&
            italic == other.italic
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
    font = font,
    bold = bold,
    italic = italic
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
    font = font,
    bold = bold,
    italic = italic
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

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM history")
    suspend fun clear()

    /** Drops every entry but the newest [capacity]. */
    @Query("DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY id DESC LIMIT :capacity)")
    suspend fun keepNewest(capacity: Int)

    /** The ids of the fonts that entries are drawn in. */
    @Query("SELECT DISTINCT font FROM history WHERE font IS NOT NULL")
    suspend fun fontIds(): List<String>
}

/**
 * Keeps configurations in the history: never two alike in a row, and never more than
 * [HISTORY_CAPACITY]. It also keeps the font files that the history and the editor use, and
 * has the others deleted.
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

    /** What bringing entries in from a backup did. */
    class Brought(val added: Int, val alreadyThere: Int)

    /**
     * Adds every entry of [entries] that the history does not hold yet, in the order given, so
     * give the oldest first. An entry the history holds anywhere is left where it is, and counted.
     */
    suspend fun bring(entries: List<HistoryEntry>): Brought = changing.withLock {
        val known = dao.all().mapTo(HashSet()) { it.toStatus() }
        var added = 0
        var alreadyThere = 0
        for (entry in entries) {
            if (known.add(entry.toStatus())) {
                dao.add(entry.copy(id = 0, shownAt = System.currentTimeMillis()))
                added++
            } else {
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
