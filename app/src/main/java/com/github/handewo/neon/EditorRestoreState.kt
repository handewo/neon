package com.github.handewo.neon

/** Editor settings that are stored in the database. */
enum class EditorField {
    TEXT,
    FONT_SIZE,
    FONT_COLOR,
    SPEED,
    BG_COLOR,
    CUTOUT,
    SHADOW,
    ORIENTATION,
    VERTICAL_MODE,
    FORCE_SCROLL,
    REVERSE,
    PREVIEW,
    FONT,
    BOLD,
    ITALIC,
    STYLE,
    PIXEL_SIZE
}

/**
 * Decides which stored settings may still be applied to the editor, and when it is
 * safe to save.
 *
 * The stored status is read asynchronously, so the user can change something before it
 * arrives. Such a change must win over the stored value. Nothing may be saved before the
 * stored status has been read, or the editor's defaults would overwrite it.
 */
class EditorRestoreState {
    /** True once the stored status has been read and handled. */
    var isLoaded: Boolean = false
        private set

    private val editedByUser = mutableSetOf<EditorField>()
    private var applyingStoredValues = false

    /** Records that [field] changed. */
    fun onEdited(field: EditorField) {
        if (!applyingStoredValues) editedByUser += field
    }

    /** Whether [field] may still take its stored value. */
    fun shouldRestore(field: EditorField): Boolean = field !in editedByUser

    /**
     * Runs [block], which writes values that come from stored state rather than from the
     * user: instance state being restored by the framework, or the stored status itself.
     */
    fun withStoredValues(block: () -> Unit) {
        applyingStoredValues = true
        try {
            block()
        } finally {
            applyingStoredValues = false
        }
    }

    /** Marks the stored status as handled. Only call it once it has been applied. */
    fun markLoaded() {
        isLoaded = true
    }
}
