package com.github.handewo.neon

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import android.content.Context
import android.content.Intent
import androidx.room.Database
import androidx.room.Room

// Define an entity to represent the editor status
@androidx.room.Entity(tableName = "editor_status")
data class EditorStatus(
    @androidx.room.PrimaryKey(autoGenerate = true) val id: Int = 0,
    val text: String,
    val fontSize: Int,
    val fontColor: Int,
    val speed: Long,
    val bgColor: Int,
    val cutout: Boolean,
    val shadow: Float,
    val orientation: Int,
    val verticalMode: Boolean,
    /** Whether the text scrolls even where it would fit the screen. */
    val forceScroll: Boolean = false,
    /**
     * Whether the text walks the other way: a line in from the left instead of the right, and a
     * vertical text down from the top instead of up from the bottom.
     */
    val reverse: Boolean = false,
    /**
     * The id of the font file the text is drawn in (see [FontStore]), or null for the phone's
     * own font.
     */
    val font: String? = null,
    /** Whether the text is drawn bold, and whether italic: either, both or neither. */
    val bold: Boolean = false,
    val italic: Boolean = false,
    /**
     * The look the text is shown in, as [DisplayStyle] names it: "plain" is the user's own
     * settings, and another style fixes some of them. The user's own values stay stored while a
     * style is on, and are back when Plain is chosen again.
     */
    val style: String = DisplayStyle.PLAIN.id,
    /**
     * The size of the dots where the style has any, from [DotMath.SMALLEST] to [DotMath.LEVELS]:
     * the smallest dots first. It is the user's whatever the style, and comes back with it.
     */
    val pixelSize: Int = DotMath.SMALLEST,
    /**
     * Whether the editor's text box shows the text the way the display will: in its size, its
     * colors and its scrolling. It is an editor setting only: neither the display nor the
     * history has it.
     */
    val preview: Boolean = true,
    /**
     * No longer used: the "Max line number" setting is gone, and the number of lines comes
     * from the text. The column stays in the database, so the entity has to have the field.
     * New rows get the setting's old default.
     */
    val maxLine: Int = OLD_MAX_LINE
)

/** What the gone "Max line number" setting was by default. See [EditorStatus.maxLine]. */
const val OLD_MAX_LINE = 3

/**
 * What a phone that has stored nothing yet starts with: the look of the store screenshots. The
 * editor's initial values take them from here, and so does what the display and [Intent.getStatus]
 * read when an extra is missing, and what a backup holds nowhere else (see [BackupFile]). The
 * sliders' `android:value` in the layout have to agree with them.
 */
object Defaults {
    const val FONT_SIZE = 100
    val FONT_COLOR = 0xFFF56C6C.toInt()
    const val SPEED = 200L
    val BG_COLOR = 0xFF686DE0.toInt()
    const val SHADOW = 17f
}

/**
 * Writes a configuration to the Intent extras the display reads. The keys are the contract
 * between Editor.kt and Display.kt, listed in CLAUDE.md; DisplayActivity reads them by name.
 */
fun Intent.putStatus(status: EditorStatus) {
    putExtra("NEON_TEXT", status.text)
    putExtra("FONT_SIZE", status.fontSize)
    putExtra("FONT_COLOR", status.fontColor)
    putExtra("BG_COLOR", status.bgColor)
    putExtra("SPEED", status.speed)
    putExtra("CUTOUT", status.cutout)
    putExtra("SHADOW", status.shadow)
    putExtra("ORIENTATION", status.orientation)
    putExtra("VERTICAL_MODE", status.verticalMode)
    putExtra("FORCE_SCROLL", status.forceScroll)
    putExtra("REVERSE", status.reverse)
    putExtra("FONT_ID", status.font)
    putExtra("BOLD", status.bold)
    putExtra("ITALIC", status.italic)
    putExtra("STYLE", status.style)
    putExtra("PIXEL_SIZE", status.pixelSize)
}

/** The configuration in those extras, or null when the Intent carries none. */
fun Intent.getStatus(): EditorStatus? {
    if (!hasExtra("NEON_TEXT")) return null
    return EditorStatus(
        id = 1,
        text = getStringExtra("NEON_TEXT") ?: "",
        fontSize = getIntExtra("FONT_SIZE", Defaults.FONT_SIZE),
        fontColor = getIntExtra("FONT_COLOR", Defaults.FONT_COLOR),
        speed = getLongExtra("SPEED", Defaults.SPEED),
        bgColor = getIntExtra("BG_COLOR", Defaults.BG_COLOR),
        cutout = getBooleanExtra("CUTOUT", false),
        shadow = getFloatExtra("SHADOW", Defaults.SHADOW),
        orientation = getIntExtra("ORIENTATION", 0),
        verticalMode = getBooleanExtra("VERTICAL_MODE", false),
        forceScroll = getBooleanExtra("FORCE_SCROLL", false),
        reverse = getBooleanExtra("REVERSE", false),
        font = getStringExtra("FONT_ID"),
        bold = getBooleanExtra("BOLD", false),
        italic = getBooleanExtra("ITALIC", false),
        style = getStringExtra("STYLE") ?: DisplayStyle.PLAIN.id,
        pixelSize = getIntExtra("PIXEL_SIZE", DotMath.SMALLEST).coerceIn(DotMath.SMALLEST, DotMath.LEVELS)
    )
}

// Create a DAO to access the database
@androidx.room.Dao
interface EditorStatusDao {
    @androidx.room.Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun save(editorStatus: EditorStatus)

    @androidx.room.Query("SELECT * FROM editor_status WHERE id = 1")
    suspend fun getLastStatus(): EditorStatus?
}

@Database(entities = [EditorStatus::class, HistoryEntry::class], version = 14)
abstract class AppDatabase : androidx.room.RoomDatabase() {
    abstract fun editorStatusDao(): EditorStatusDao
    abstract fun historyDao(): HistoryDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "editor_database"
                ).addMigrations(MIGRATION_1_2)
                    .addMigrations(MIGRATION_2_3)
                    .addMigrations(MIGRATION_3_4)
                    .addMigrations(MIGRATION_4_5)
                    .addMigrations(MIGRATION_5_6)
                    .addMigrations(MIGRATION_6_7)
                    .addMigrations(MIGRATION_7_8)
                    .addMigrations(MIGRATION_8_9)
                    .addMigrations(MIGRATION_9_10)
                    .addMigrations(MIGRATION_10_11)
                    .addMigrations(MIGRATION_11_12)
                    .addMigrations(MIGRATION_12_13)
                    .addMigrations(MIGRATION_13_14)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}

// Booleans are written as 0/1. SQLite before 3.23, as shipped on API 28 and 29, has no
// boolean constants and would store `false` as the text 'false' instead of the number 0.
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE editor_status ADD COLUMN cutout INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE editor_status ADD COLUMN shadow REAL NOT NULL DEFAULT 30")
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE editor_status ADD COLUMN orientation INT NOT NULL DEFAULT 0")
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE editor_status ADD COLUMN verticalMode INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE editor_status ADD COLUMN maxLine INTEGER NOT NULL DEFAULT 1")
    }
}

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Must be what Room creates for HistoryEntry: it compares column names, types,
        // nullability and the primary key when the database is opened.
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `history` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`text` TEXT NOT NULL, " +
                "`fontSize` INTEGER NOT NULL, " +
                "`fontColor` INTEGER NOT NULL, " +
                "`speed` INTEGER NOT NULL, " +
                "`bgColor` INTEGER NOT NULL, " +
                "`cutout` INTEGER NOT NULL, " +
                "`shadow` REAL NOT NULL, " +
                "`orientation` INTEGER NOT NULL, " +
                "`verticalMode` INTEGER NOT NULL, " +
                "`maxLine` INTEGER NOT NULL, " +
                "`shownAt` INTEGER NOT NULL)"
        )
    }
}

val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE editor_status ADD COLUMN forceScroll INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE history ADD COLUMN forceScroll INTEGER NOT NULL DEFAULT 0")
        // On, as the text box always was the preview before the switch existed.
        db.execSQL("ALTER TABLE editor_status ADD COLUMN preview INTEGER NOT NULL DEFAULT 1")
    }
}

val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Null is the phone's own font, which every configuration had before a font could be chosen.
        db.execSQL("ALTER TABLE editor_status ADD COLUMN font TEXT")
        db.execSQL("ALTER TABLE history ADD COLUMN font TEXT")
    }
}

val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // None was saved for good before saving existed.
        db.execSQL("ALTER TABLE history ADD COLUMN saved INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Off, as every configuration was drawn before the buttons existed.
        db.execSQL("ALTER TABLE editor_status ADD COLUMN bold INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE editor_status ADD COLUMN italic INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE history ADD COLUMN bold INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE history ADD COLUMN italic INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Plain, as every configuration was drawn before styles existed.
        db.execSQL("ALTER TABLE editor_status ADD COLUMN style TEXT NOT NULL DEFAULT 'plain'")
        db.execSQL("ALTER TABLE history ADD COLUMN style TEXT NOT NULL DEFAULT 'plain'")
    }
}

val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // The smallest dots, as every configuration had before the size could be chosen.
        db.execSQL("ALTER TABLE editor_status ADD COLUMN pixelSize INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE history ADD COLUMN pixelSize INTEGER NOT NULL DEFAULT 1")
    }
}

val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Off, as every configuration walked before the direction could be chosen.
        db.execSQL("ALTER TABLE editor_status ADD COLUMN reverse INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE history ADD COLUMN reverse INTEGER NOT NULL DEFAULT 0")
    }
}
