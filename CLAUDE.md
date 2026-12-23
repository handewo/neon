# CLAUDE.md

Guidance for AI coding agents working in this repository.

## Project overview

**Neon** (`com.github.handewo.neon`) is a small, offline Android app that scrolls text across the full screen like a neon sign. It is published on F-Droid.

- Ad-free, no analytics, and **no Android permissions** (do not add any).
- Single Gradle module: `:app`.
- Four activities, plain XML views (AppCompat/Material Components). Compose is enabled in the build but **not used at runtime**.
- User settings are stored in a local Room database; the display state is passed to the display activity through Intent extras.
- Supported locales: English (`values/`), Simplified Chinese (`values-zh-rCN/`), Traditional Chinese (`values-zh-rTW/`, in the words of Taiwan), French (`values-fr/`), German (`values-de/`), Spanish (`values-es/`), Korean (`values-ko/`) and Japanese (`values-ja/`). The last six came on 2026-12-22. The app's name stays `Neon` in every language but the two Chinese ones, which say 霓虹灯 and 霓虹燈.

## Build and test

Requirements: JDK 17 (AGP 8.7 requirement), Android SDK Platform 34. Open in Android Studio or set `ANDROID_HOME`; `local.properties` is not committed.

```bash
./gradlew assembleDebug              # build debug APK
./gradlew installDebug               # install on a connected device/emulator
./gradlew testDebugUnitTest          # host unit tests
./gradlew connectedDebugAndroidTest  # instrumented tests (needs a device)
./gradlew lintDebug                  # Android lint
./gradlew assembleRelease            # unsigned release build (no signingConfig)
```

Notes:

- CI is `.github/workflows/android.yml`. On pushes to `main` and on pull requests it runs `testDebugUnitTest`, `lintDebug` and `assembleDebug`. It does not build the release variant or run instrumented tests, so run `assembleRelease` and `connectedDebugAndroidTest` locally before a release.
- Release builds have no signing config, so `assembleRelease` produces an unsigned APK. F-Droid builds from source. SnakeYAML names `java.beans`, which Android does not have, in code the app never runs; `proguard-rules.pro` tells R8 not to warn, and without that line the release build fails while the debug build does not.
- `versionCode`/`versionName` live in `app/build.gradle.kts`; bump `baseVersionCode` and `versionName` for a release.
- A release has a changelog for F-Droid, which shows it as What's new: `metadata/<locale>/changelogs/<versionCode>.txt`, in every language of the listing, as plain text of at most 500 characters. F-Droid gives a file to the build whose versionCode is exactly the number in its name, so a release needs four files per language, one for each code it gets (`baseVersionCode * 10 + 1` to `4`); a file that matches no build is ignored. The next release finds 0.7's files under `81.txt` to `84.txt` to copy. F-Droid reads them from the source it builds, so they arrive with the build of that release.
- Release builds are split per ABI (one APK each for armeabi-v7a, arm64-v8a, x86 and x86_64), and `onVariants` rewrites each split's `versionCode` to `baseVersionCode * 10 + abiCode` (armeabi-v7a = 1, arm64-v8a = 2, x86 = 3, x86_64 = 4). Passing `-PabiFilter=<abi>` disables the splits and builds a single APK for that ABI.
- Dependency versions are managed in `gradle/libs.versions.toml` (version catalog). Prefer adding dependencies there.
- Every dependency comes from Google's Maven repository or Maven Central; nothing needs JitPack. The one library beyond AndroidX and Material is SnakeYAML, which reads the backup files; they are written without it.
- Toolchain: Gradle 8.9, AGP 8.7.3, Kotlin 2.0.0, KSP 2.0.0-1.0.22, minSdk 28, compile/targetSdk 34, Java/Kotlin target 11.
- Lint reports nothing, 0 errors and 0 warnings, since 2026-12-22; keep it that way. What it reported before is gone: the template's unused colors (`values/colors.xml`), the round launcher icon's layers, which were byte for byte the square one's (it uses the same files now), the `mipmap-anydpi-v26` folder (minSdk is 28, so the qualifier said nothing; it is `mipmap-anydpi`), and the outdated `core-ktx` version. The one check that is off is `ChromeOsAbiSupport`, in the `lint` block of `app/build.gradle.kts`: it reads the text of `ndk.abiFilters`, which here is the one ABI an F-Droid build names in `-PabiFilter`, while the release splits include x86_64.

## Architecture

### Runtime flow

1. `EditorActivity` (launcher, `Editor.kt`) shows the editor, loads the saved `EditorStatus`, and binds all controls. The text box itself is a live preview: while it is not being edited in, `TextScroller` scrolls its text with the current settings. Every control calls `updateScroller()` after it changes a setting. The page runs, from the top: the text box, Live preview, the sliders (font size, speed, shadow), Font color and Background, Bold and Italic, Font, Lock orientation, the three switches (cutout, vertical, Force scroll), and Save and Load; each row of it is placed with `layout_below` in a RelativeLayout. **Live preview** is the switch under the text box, on by default: switched off, the box is a plain editor at a comfortable size, an outlined text field that wraps its text, so a long text can be typed whatever the font size the display will use (issue #10; see Live preview in the editor). **Font color** and **Background** open the app's own color picker (`showColorPicker()` in `ColorPicker.kt`): a Material 3 dialog with a field holding the color code and the colors of `PICKER_COLORS` as a grid of swatches (a scale from white to black on top, then the color families across and their shades from light to dark downwards). It opens on the current color: its code in the field and its swatch ticked. Tapping a swatch puts its code in the field. A typed code (`#33FF22`, `33FF22` or the short `#3F2`, see `SwatchColors.parse()`) ticks its swatch if it has one and is accepted otherwise, so any color can be chosen, not only the offered ones. OK, or Done on the keyboard, applies the color the field names, unless it is still the color the dialog opened with; OK is disabled while the field names no color. Canceling the dialog changes nothing. **Font** is a dropdown above Lock orientation, for a font file of the user's own, a TTF or OTF (`FontStore.kt`): its list holds the phone's own font, the chosen one and the way to pick a file, which opens the system's file picker. A file that is no font is refused with a message. A chosen font is drawn by the display, by the text box while it is the preview, and by its entry in the history, and it is kept with the configuration like any other setting. **Bold** and **Italic** are two buttons on the line under the color buttons (`App.StyleToggleButton`), each of which can be on by itself and both together, so the text is drawn bold, italic, or bold and italic (`textStyle()` in `TextStyle.kt`): by the display, by the text box while it is the preview, and by its entry in the history. Outlined like the other buttons while off, they are filled with the theme's primary color while on (`res/color/style_toggle_*.xml`), as Material 3 would fill a checked button with a pale container color. **Font color**, **Background**, **Bold** and **Italic** are four buttons of one size in two rows of two, as wide as the page's fields, in the style `App.OutlinedButton`: outlined, 48 dp high, with corners of 8 dp, because the owner finds Material 3's pill shape ugly; their labels stay on one line. **Save** and **Load** have the same style, so the page keeps one shape for its buttons. A label that is too long for its button is made smaller to fit before an ellipsis cuts it.
2. Pressing **Display** starts `DisplayActivity` with Intent extras (font size, colors, speed, shadow, orientation, cutout, vertical mode, force scroll), and keeps that configuration in the history (see Persistence). **Display** is a floating action button with a play icon, pinned to the bottom-right corner above the scrolling editor, so it is reached from anywhere on the page; its text exists only as the label screen readers say. It is tinted with `colorPrimary` and `colorOnPrimary`, like the filled button it replaced: Material 3 gives a floating button the pale `colorPrimaryContainer` by default, which the owner did not want.
3. `DisplayActivity` (`Display.kt`) renders the text fullscreen and starts an infinite `ObjectAnimator`:
   - Horizontal mode: `translationX` from screen width to `-textWidth`. Line breaks cannot be shown on one line, so `onCreate` turns them into spaces.
   - **Text that fits stands still; Force scroll makes it walk anyway.** The display starts no animator where the text fits (`DisplayMath.scrolls()`), and neither does the editor's preview. **Force scroll** is a switch under Vertical scroll (`EditorField.FORCE_SCROLL`), off by default, that works in both modes: a short line then crosses the screen, and a vertical text crosses it too, from the bottom edge of the screen to its top edge, because under Force scroll the vertical band is the whole screen (`DisplayMath.verticalViewportHeight()`). That band is the display's alone, by the owner's choice: the editor's preview keeps a box as tall as the text.
   - Vertical mode: text is measured with `StaticLayout`; the scrolling viewport is as tall as the whole text, at most a screen high, and the text scrolls through it via `translationY` when it is taller than that, which is when more lines than fit on the screen. A line that wraps counts for every line it takes, and an empty line is a line. There is no setting for the number of lines: the "Max line number" slider is gone. Line breaks are kept, and long lines wrap to the screen width.
   - The text is drawn in the font that the `FONT_ID` extra names, or in the phone's own font when there is none or its file is gone, and in the style that the `BOLD` and `ITALIC` extras name. `DisplayActivity` sets both before the text is measured, as the style makes the text wider.
   - `LinearInterpolator`, `INFINITE`/`RESTART`.
   - The animator is paused in `onStop`, resumed in `onStart` (unless a tap stopped the text) and canceled in `onDestroy`. It never ends on its own, and the framework holds a running animator, so without the cancel every display screen would leak.
   - **A tap anywhere on the display stops the walking text, and the next tap lets it walk on from where it stopped** (`onDisplayTap()`, the flag `stoppedByTap`). It stays stopped through `onStop` and `onStart` until the next tap. A swipe is not a tap and does nothing. A display that Android recreates starts afresh, walking.
   - The root of `activity_display.xml` is `DisplayView`: it reports a click for a tap but not for a swipe, measures its content as wide as the text the way a `HorizontalScrollView` does, and never scrolls. **Do not put a scroll view there.** The root used to be a `HorizontalScrollView`, which scrolled and flung with the finger; its scroll offset then shifted every later pass, so after a swipe to the left only the end of the text was shown (issue #7).
   - **A view is drawn only inside its parent.** In horizontal mode the band (`display_constraint`) is only as wide as the line. That is wider than the screen for a line that walks by itself, but a line shorter than the screen walks only under Force scroll, and it left its band at once: the screen stayed blank for the whole pass, and the line showed only in a strip at the left edge as wide as itself, at the end of the pass. So `startScrolling()` makes the line's view at least as wide as the screen (`displayText.minWidth`) before a horizontal pass starts. It was found by rendering, after the checks of Force scroll had passed: they looked at the animator and at positions, not at pixels. A check of what the display shows has to read pixels.
   - In vertical mode `display_constraint` is the band of visible lines: `startScrolling()` cuts it to the viewport height and centers it, and the text view, as tall as its lines, scrolls through it. The text view has to ask for a layout itself after its size is set (`requestLayout()`). ConstraintLayout 2.0.1 ignores the new size of a child that does not, and the view then stays as high as the band, so only its first lines are ever drawn.
   - `TextScroller`, which makes the editor's text box scroll, moves its text by the same rules because it uses the same `DisplayMath`: same duration for a speed, same start and end. It is laid out separately from the display, so a change to the display's motion must be made there too, unless it is meant for the display alone. The whole-screen band under Force scroll is: by the owner's choice the editor's preview does not copy it.
4. The editor's overflow menu has **Export**, **Import** and **About**. **Export** and **Import** are the backups (see Backups). **About** starts `AboutActivity` (`About.kt`): a static page showing the installed version (`versionName` and `versionCode`), the MIT license text, and links to GitHub, F-Droid and the issue tracker. Each link is handed to the browser with `ACTION_VIEW`; the app itself never opens a network connection.
5. `Status.kt` contains the Room `EditorStatus` entity, DAO, database, and migrations. There is only **one row, with `id = 1`**.
6. At the end of the editor page are **Save** and **Load**, two buttons of one size (`save_history_buttons`). **Save** keeps what the editor shows for good, as the user asks for it (nothing in the box: nothing is saved). **Load** (the view `history_button`) starts `HistoryActivity` (`HistoryActivity.kt`): the configurations the user saved at the top under a heading, then the history under another, each part the newest first, every entry drawn in its own style at one font size (`HistoryStyle` in `History.kt`). Tapping an entry returns it to the editor, which puts it on every control through `loadStatus()` and saves it. The star of an entry saves it for good, or stops keeping it. Deleting an entry and clearing the history both ask first. The button is called **Load** and not History because it is the counterpart of **Save** beside it, and what Save keeps is found through it; "Restore" would read as going back to an earlier state or as bringing back a backup, which is Import's. The screen keeps the name History: its title, its part of the list and "Clear history" still use `history_title` or say history, and only the button uses `load_title`.

### What a fresh install starts with

On a phone that has stored nothing yet the editor shows "Hello" at a font size of 100 with a shadow of 17, in `#F56C6C` on a background of `#686DE0`: the look of the store screenshots. The first launch writes these values into the row with `id = 1`, and from then on what was stored counts; an update never changes them. They are in one place, the object `Defaults` in `Status.kt`, which the editor's initial values, what `DisplayActivity` and `Intent.getStatus()` read when an extra is missing, and what a backup holds nowhere else take them from. The sliders' `android:value` in `activity_editor.xml` have to agree with them. Both colors are among `PICKER_COLORS`, so each picker opens with its swatch ticked.

### Backups: Export and Import (issue #4)

**Export** and **Import** are in the editor's overflow menu, where **About** is. Each asks first what parts to take: **Settings**, the editor's settings with its text; **History (n)**, the configurations that were put on display; and **Fonts (n · size)**, when the two are drawn in fonts of the user's own. In Export the fonts are not ticked by default, as they are what makes a file large; in Import every part the file holds is ticked. Export then has the system's file picker make a document (`neon-backup.yaml`, type `application/yaml`); Import has the picker open one, reads it, and asks what of it to bring in.

- The file is YAML, written and read by `BackupFile` in `Backup.kt`, which is kept free of Android calls and unit-tested on the host. It is written line by line without a library, so that nothing large is held whole. It is read with SnakeYAML (`org.yaml:snakeyaml`, from Maven Central), except for the fonts. The file holds `app: Neon`, `format: 1`, and up to three parts: `settings`; `history`, the newest first; and `fonts`, the font files the two are drawn in, as a block of lines of 76 characters of base64.
- **A font never goes through the YAML library when a file is read, and is never on one line.** The library reads a value on one line by copying all it has read so far each time it reads more: on a computer it took 8 seconds for 8 million characters and four times that for twice as many. The owner's font, 29 million characters on one line, kept "Reading the backup…" up for minutes. So `CutOut` in `Backup.kt` reads the file line by line, decodes the lines of a font as they come, and gives the library the document with a mark in their place. A font of 22 MB is read in 0.2 seconds on a computer. A font is written from its file as the backup is written, not read first.
- Only a `file: |` under the file's own `fonts:` is a font file: a sentence's text may hold such a line. A `file:` written as one quoted value, so a small one, is read as it is.
- Limits, as `Problem.TOO_LARGE`: 128 million characters in a file, 4 million in its settings and history, which are held whole to be read, and 48 MB in a font. A line of more than a million characters is refused too (`Problem.TOO_LONG_A_LINE`), as that is what takes minutes.
- Every text is written in double quotes on one line and every color as its code. The orientation is a word (`no`, `portrait`, `landscape`, `reverse_portrait`, `reverse_landscape`). Every history entry says `saved: true` or `saved: false`, so a backup brings back what the user saved as saved. The file can be edited by hand.
- What a file does not hold of the settings is what `Defaults` says, so a file of an older or a newer version still reads. What it holds in the wrong type gets the whole file refused with the place (`NotABackup` with `Problem.INVALID`), so that nothing is imported other than it was written. A file of a newer format is refused too (`Problem.NEWER`), one that is no backup at all as well (`Problem.NOT_A_BACKUP`).
- Import brings the fonts in first (`FontStore.restore()`, as picking each file would; when their box was ticked), then adds the history entries the history does not hold anywhere (`HistoryStore.bring()`; ones it holds are left where they are, and saved when the file's are), then puts the settings on every control (`loadStatus()`, which saves them). The settings are replaced; the history is added to. A font in the file that nothing uses is deleted again by the next pruning of the fonts.
- `BackupStore` reads and writes the files where the user picks them, through the system's file picker, which needs no permission.
- What was chosen in the Export dialog is kept in the instance state while the picker is open: Android can end the activity and build it again for the file picked.
- The dialogs are built in `Editor.kt`. A Material dialog shows either its message or its list, never both, so the boxes are a view of the dialog's own (`dialog_backup_parts.xml`). The hint and the boxes all start hidden in the layout, and the code shows the ones there are.

### Persistence

- Database: `editor_database`, schema version **11**, built in `AppDatabase.getDatabase()`.
- `EditorStatusDao` exposes `save` (`INSERT ... REPLACE`) and `getLastStatus()` (`WHERE id = 1`).
- The history is the `history` table, one `HistoryEntry` per configuration that was put on display (`History.kt`):
  - `HistoryStore.add()` keeps a configuration unless the newest entry `showsTheSameAs()` it, then drops every entry that is not saved beyond `HISTORY_CAPACITY` (100) with `keepNewest()`. The editor does not offer a blank text to it.
  - A configuration the user wants to keep for good is **saved**: `HistoryEntry.saved`, a column of the history table, so there is one list and not two. `HistoryStore.keep(status)` is the Save button: a configuration that is saved already is not saved twice (the message says "Already saved"), and one the history holds is saved where it is, not added again. The star of an entry calls `HistoryStore.setSaved(id, saved)`. The history screen lists `HistoryStore.list()` (`ORDER BY saved DESC, id DESC`): what is saved at the top, then the history. Neither `keepNewest()` nor `clear()` takes a saved entry, and "Clear history" says so. An entry that is no longer saved is the history's again, where it was.
  - "The same" means every setting, force scroll, the font, bold and italic, font size and speed included. When an entry was shown, and with what id, does not count, nor whether it is saved.
  - Adds are serialised with a mutex: Display can be pressed again before the previous entry is written.
  - `EditorStatus` and `HistoryEntry` carry the same settings; `toHistoryEntry()` and `toStatus()` convert. `Intent.putStatus()` and `Intent.getStatus()` write and read them through the Intent extras.
- A font of the user's is a file in `files/fonts`, kept by `FontStore` and named by the SHA-256 of its content and the name it was picked under, so that one file serves everything that uses that font. The `font` columns of `editor_status` and `history` hold that id; null is the phone's own font. The file is a copy, so nothing happens to the font when the original is moved or deleted, and no permission is needed for it. `HistoryStore` has every font file deleted that no entry and not the editor uses, after each change to the history and after each change of the editor's font, saved or not. One picked within the last minute is left alone, and what an import that was cut short left is deleted after an hour. A font whose file is gone, as after Android's own backup brought back the settings and not the fonts, draws in the phone's own font. The app's own Export takes the font files along (see Backups).
- The editor restores from the DB in `onCreate` inside `lifecycleScope.launch`, and saves in `onPause` on `NeonApplication.applicationScope`, so the write outlives the activity.
- `EditorRestoreState` coordinates restore and save:
  - Nothing is saved before the stored status has been read (`isLoaded`), or the editor's defaults would overwrite it.
  - The restore is never canceled. It is applied field by field with `restore(EditorField.X) { ... }`, which skips only the fields the user already changed on the current instance.
  - Widget listeners report user edits with `restoreState.onEdited(EditorField.X)`. Code that writes saved values instead of user input (`onRestoreInstanceState`, applying the stored status) must run inside `restoreState.withStoredValues { ... }`, or it is mistaken for a user edit and the stored value is skipped.
- The `maxLine` column of `editor_status` and `history` is left over from the "Max line number" setting, which is gone: the number of lines comes from the text. Nothing reads it. It stays because dropping a column takes a migration that rebuilds the tables; new rows get `OLD_MAX_LINE`.
- Migrations `MIGRATION_1_2` … `MIGRATION_10_11` are hand-written and registered in `AppDatabase`. Never bump `@Database(version = ...)` without adding and registering a migration. A `CREATE TABLE` in a migration must be exactly what Room generates for the entity; compare with `CREATE TABLE IF NOT EXISTS` in the generated `AppDatabase_Impl`. Write booleans as `0`/`1`, not `false`/`true`: the SQLite on API 28 and 29 (3.22) has no boolean constants and would store `false` as the text `'false'`.

### Intent contract (must stay in sync between `Editor.kt` and `Display.kt`)

| Key | Type | Meaning |
| --- | --- | --- |
| `NEON_TEXT` | String | Text to scroll; line breaks are kept in vertical mode and become spaces in horizontal mode |
| `FONT_SIZE` | Int | Text size in sp |
| `FONT_COLOR` | Int | ARGB font color (also used for shadow/glow) |
| `BG_COLOR` | Int | ARGB background |
| `SPEED` | Long | 5–2000; **higher = faster** |
| `CUTOUT` | Boolean | Draw into display-cutout area |
| `SHADOW` | Float | Shadow radius (glow strength) |
| `ORIENTATION` | Int | 0 = unchanged, 1 = portrait, 2 = landscape, 3 = reverse portrait, 4 = reverse landscape |
| `VERTICAL_MODE` | Boolean | Scroll vertically instead of horizontally |
| `FORCE_SCROLL` | Boolean | Scroll even where the text would fit |
| `FONT_ID` | String? | Id of a font file the user picked (`FontStore`); absent or null is the phone's own font |
| `BOLD` | Boolean | Draw the text bold |
| `ITALIC` | Boolean | Draw the text italic |

`putStatus()` and `getStatus()` in `Status.kt` write and read these keys for the display and for an entry picked in the history. `DisplayActivity` reads them by name, so a key may never be renamed on one side only.

Speed mapping in `DisplayActivity`: `duration = (20450 - speed * 10).coerceIn(100, 60000)` ms. This is intentionally inverted (larger slider value = shorter duration = faster scroll).

### Live preview in the editor

The editor's text box doubles as the preview; there is no second view for it. `TextScroller.kt` owns this.

- While **Live preview** is on (`EditorActivity.preview`), the box is the preview whenever it does not have focus, and an ordinary editor at the display's font size whenever it does (`updateScroller()` sets `scroller.active = preview && !hasFocus`).
- **Live preview** is the switch right under the text box (`EditorField.PREVIEW`, stored in `EditorStatus.preview`, on by default). It starts on in two places that have to agree, the activity's `preview` field and `android:checked="true"` in the layout: with the switch drawn as off while the preview is on, the first tap on a fresh install only puts the switch right. Switched off, the box is a plain editor that never scrolls as the preview does: an outlined text field (the `TextInputLayout` `editor_text_layout`, label `editor_text_label`) inset like the other fields, its text at `editor_text_size` (18 sp, `dimens.xml`) in the theme's colors and without glow. Its text wraps, and the box grows with it up to a screenful of lines, in vertical mode too; beyond that it scrolls inside while it is edited in (`TextScroller.plainEditor`). In horizontal mode Enter is "Done" there, because a line break would only be a space on the display; in vertical mode it makes a line break. `updateEditorTextSize()`, `updateEditorFontColor()`, `updateEditorBgColor()` and `updateEditorTypeface()` put the display's size, colors, font and style on the box only while the preview is on; `showPreview()` puts one state or the other on it. The switch does not call `releaseTextFocus()` when it turns the preview off: it is there to type by, so the keyboard stays open and the cursor in the box; turned on, it does, as the preview scrolls only while the cursor is out of the box. The setting belongs to the editor only: the Intent extras and the history do not carry it, and an entry picked in the history leaves it as it is. The settings of a backup carry it, as `live_preview`.
- **The frame of a text field stays around the box for good, as the box's own background.** Material puts the outline on the EditText's background once and never again (it keeps that it has done so), so nothing may replace that background. The preview is the same box, drawn by `showBoxAsPreview()`: no stroke, square corners, filled with the display's color (`boxBackgroundColor`), at the page's edge, with the space above and below its text that the box had before it had a frame (`editor_box_padding_top` and `_bottom`), and with the frame's label handed to the box. `showBoxAsTextField()` puts the stroke, the corners, the padding, the margins and the label back. `updateEditorBgColor()` colors the frame's box, not the EditText.
  Four things about that frame cost a round of testing. The box takes the frame's text style, whose letter spacing made the preview's text 7% wider than the display's, so the layout sets `android:letterSpacing="0"`. The frame hands its label to the box when the label is switched off and takes none back by itself, so the label is set again every time it is switched on. The outline gets its gap behind the floating label only from a frame whose label was on as the layout inflated it, which is why the layout starts with the label on and `onCreate` takes it off at once. And `setSingleLine()` does not undo an Enter key that was set before, so `updateEditorMode()` sets `imeOptions` for every mode. The preview is to look as it did before the frame existed: renders of the tree before it were kept, and the new ones were compared with them pixel for pixel.
- The `ScrollView` (`editor_scroll`) is given the focus in `onCreate`, so the box starts out as the preview instead of with the cursor in it. This has to be done in code: a `ScrollView` sets "content first" for focus in its own constructor, which overrides `descendantFocusability` from XML.
- Touching a slider or a switch of the display's settings, or tapping a color button, calls `releaseTextFocus()`: the keyboard closes and the preview starts. Without that, typing first and then dragging a slider would leave the box in editing mode.
- `TextScroller` decides how many lines the box shows and whether it ellipsizes. `EditorActivity` only switches single-line mode, which it does for the preview in horizontal mode alone (`isSingleLine = preview && !verticalMode`), and must call `textScroller.refresh()` afterwards: switching single-line mode (`isSingleLine`, which is `setSingleLine()`) replaces the height limit, because a `TextView` keeps only one limit, either lines or pixels. A plain editor does not ellipsize: it keeps every line and scrolls inside beyond a screenful.
- In vertical mode the box is as tall as the whole text, wrapped lines counted, at most a screen high, and it stays that tall under Force scroll: the display's whole-screen band (a text that fits crossing the screen from its bottom edge to its top edge) is the display's alone, by the owner's choice. `TextScroller.maxHeight` is the screen's height. The text stands still in the box when it fits, unless Force scroll is on (`TextScroller.forceScroll`), and walks through it then. While the box is edited in, it grows with its text up to as many lines as fit on a screen and scrolls inside beyond that; the limit is set when the box takes the focus, so it does not depend on the text.
- Never change a view's layout limits from inside a layout pass (for example in an `OnLayoutChangeListener`). It does not reliably cause another pass, so the wrong size stays on screen.
- A `TextView` scrolls its own content the usual way: scroll `-w` puts the text entirely before the view, `+t` entirely past it.

### Fullscreen / cutout / orientation

- `DisplayActivity` hides system bars via `WindowInsetsControllerCompat` and uses immersive behavior.
- `window.attributes.layoutInDisplayCutoutMode` is `ALWAYS` on API 30+ and `SHORT_EDGES` on API 28–29.
- When the cutout switch is off, an `OnApplyWindowInsetsListener` pads the content root by the display-cutout safe insets.
- `startScrolling()` runs after layout and uses the padded content-root dimensions, so cutout size is measured once and not subtracted twice.
- Orientation is requested with `requestedOrientation` based on the `ORIENTATION` extra.

## File map

```
app/src/main/java/com/github/handewo/neon/
  About.kt              About page: installed version, license text, links
  Backup.kt             The backup file: YAML, what it holds, how it is read and refused
  BackupStore.kt        Reads and writes backup files where the user picks them, and brings their fonts in
  ColorPicker.kt       The color picker: a Material 3 dialog, a grid of square swatches, the tick and outline rules
  Editor.kt             Editor UI, control bindings, DB restore/save, Intent construction
  EditorRestoreState.kt Which stored settings may still be applied, and when saving is allowed
  FontStore.kt          Fonts of the user's own: the files picked, copied into the app and named by their content, and the typefaces built from them
  TextStyle.kt          Whether the text is bold or italic, as the style of a typeface
  History.kt            The history: entry, DAO, HistoryStore (saving for good, dedupe and capacity), HistoryStyle
  HistoryActivity.kt    Lists what is saved and the history; an entry picked there goes back to the editor, and its star saves it for good
  Display.kt            Fullscreen scrolling activity, cutout/orientation/insets, animation, tap to stop
  DisplayMath.kt        Scroll math: duration, viewport height, offsets
  DisplayView.kt        The display's root: the whole text in the layout, no scrolling, a tap is not a swipe
  NeonApplication.kt    Application-scoped coroutine that DB saves run on
  TextScroller.kt      Makes the editor's text box scroll its own text, by the same rules as the display
  Status.kt             Room entity, DAO, database, and migrations
  SwitchRow.kt          A row of the editor page with a label and a switch: where the label would leave the switch too little room, it wraps and the switch keeps its own width
  ui/theme/             Unused Jetpack Compose theme template files (do not assume Compose UI)

app/src/test/java/com/github/handewo/neon/
  DisplayMathTest.kt, EditorRestoreStateTest.kt   Host unit tests for logic kept free of Android dependencies
  HistoryEntryTest.kt, HistoryStyleTest.kt      Unit tests for the history's comparisons (saving not among them) and its drawing rules
  ColorPickerTest.kt                               The picker's colors and their order, its tick and outline rules, and what a color code may look like
  FontFilesTest.kt                                 How a file is told to be a font, how a stored one is named and by what hash
  BackupFileTest.kt                                The backup file: what is written is read again, a font of many megabytes in no time, and what is wrong says where
  TextStyleTest.kt                                 The four styles a text can have

app/src/main/res/
  layout/activity_about.xml     About page (ScrollView); one two-line row per link
  layout/activity_history.xml   History screen: the list, or a line saying it is empty
  layout/history_item.xml       One history entry: its text in its own style, a caption, its star and a delete button
  layout/history_section.xml    The name of a part of the history screen above its entries: Saved, or History
  layout/color_swatch.xml       One color of the picker: a square cell of that color
  layout/dialog_color_picker.xml The picker's content: the color-code field above the swatches
  layout/dialog_backup_parts.xml    Export and Import: a box for each part of a backup that there is
  layout/dialog_backup_progress.xml What is shown while a backup is read, written or brought in
  drawable/ic_delete.xml        Delete icon of a history entry
  drawable/ic_star.xml          Full star: an entry saved for good
  drawable/ic_star_outline.xml  Star's outline: Save, and an entry that is only history
  drawable/ic_check.xml         Tick on the chosen color
  layout/activity_editor.xml    Editor screen: the scrolling page, with the floating Display button above it (a <merge> root)
  drawable/ic_history.xml       Icon of the Load button: Material's history icon, as what it loads comes from the history
  drawable/ic_play.xml          Icon of the Display button
  layout/activity_display.xml   Fullscreen DisplayView + ConstraintLayout
  menu/editor_menu.xml          Editor overflow menu (Export, Import, About)
  menu/history_menu.xml         History overflow menu (Clear history)
  values/strings.xml            English strings, plus everything marked translatable="false"
  values-zh-rCN/strings.xml     Simplified Chinese strings
  values-zh-rTW/strings.xml     Traditional Chinese strings (Taiwan)
  values-fr/, values-de/, values-es/, values-ko/, values-ja/strings.xml   French, German, Spanish, Korean and Japanese strings
  values/arrays.xml             Orientation dropdown options
  values/dimens.xml             Sizes of the color picker, the text size of the editor's box while Live preview is off, and the space above and below the preview's text
  values/color/                 Bold and Italic: what the buttons look like on and off
  values/themes.xml, style.xml  App themes (Material3 DayNight / fullscreen display), and the styles of the color swatch, the editor page's outlined buttons and the Bold and Italic buttons
  xml/                          Backup/data-extraction rules

metadata/                       F-Droid listing: en-US (title, descriptions, screenshots, icon), zh-CN and, since 2026-12-23, fr, de, es, ko, ja and zh-TW (title, short and full description); every language has changelogs/<versionCode>.txt, the What's new of a release
.github/workflows/android.yml   CI: unit tests, lint, debug build
gradle/libs.versions.toml       Version catalog
```

## Conventions

- Kotlin official style, 4-space indentation, no semicolons. XML resources use `snake_case` IDs.
- All user-visible text must be a string resource and added to `values/strings.xml` and to the `strings.xml` of every other locale: `values-zh-rCN/`, `values-zh-rTW/`, `values-fr/`, `values-de/`, `values-es/`, `values-ko/` and `values-ja/`. Lint fails the build on a string that a locale lacks (`MissingTranslation`), and CI runs lint. Text that must not be translated (URLs, the license text, brand names) is marked `translatable="false"` and exists only in `values/strings.xml`.
- A translation keeps the format arguments where the English has them, and a plural has exactly the quantities its language uses, as lint checks: `one`, `many` and `other` for French and Spanish (`many` is the form of round millions), `one` and `other` for German, `other` alone for Korean, Japanese and Chinese. An apostrophe is escaped (`\'`), and in French a question mark is preceded by the non-breaking space, written as the escape `\u00a0`. The editor page stays whole up to font scale 2.0 in every language, English included (checked on Robolectric; the repo's own tests do not cover it). Four things keep it so. A label of the six outlined buttons that is too long for its button is made smaller to fit. A row with a switch is a `SwitchRow`: where its label would leave the switch narrower than a switch needs, the label takes only the rest of the row, wraps, and makes the row taller. The two rows with a dropdown wrap their content and are at least as high as they were fixed, so that the field grows with its font. And the floating label of a field can neither wrap nor shrink, so it has to be short enough for the room the field has at font scale 2.0: that is why the French say "Couleur texte" for Font color and "Fixer l'orientation" for Lock orientation, the Spanish "Desplazar en vertical" for Vertical scroll and "Fijar orientación", and the German "Rotation sperren".
- Use `dp` for layout dimensions in new code (some existing XML incorrectly uses `sp` for heights/margins).
- Keep the existing pattern: `AppCompatActivity` + `setContentView(...)` + `findViewById`; use `lifecycleScope` for Room calls.
- Use Material Components (`com.google.android.material.*`), not new Compose UI. `NeonTheme`/`Color.kt`/`Type.kt` are leftover templates.
- The color picker is written in the app (`ColorPicker.kt`) on purpose. Material Design 3 has no color picker, the picker libraries for XML views are not Material 3, and the Material 3 ones are Compose-only. Do not add a picker library. Two things about Material's dialog builder that cost a round of testing: a view handed to `setView()` gets no padding of its own, and the `setBackgroundInset...()` setters take pixels, not a dimension resource.
- Keep the app free of permissions, ads, analytics, and network calls. A font file is picked through the system's file picker and copied into the app, which needs no permission.
- A button that can be on is a `MaterialButton` with `android:checkable="true"` (Material 1.12.0 has no `app:checkable`, and its listener is `addOnCheckedChangeListener`), styled like `App.StyleToggleButton`: the theme's primary color while on, not a pale container color. `App.StyleToggleButton` builds on `App.OutlinedButton`, the style of every outlined button of the editor page. Buttons that form a group are one size, and none of them is a pill.
- When changing display behavior, update the editor UI, `EditorStatus`, the Intent extras, and `DisplayActivity` together.
- Preserve the single-row (`id = 1`) database model unless intentionally redesigning persistence.

### Recipe: adding a persisted display setting

1. Add the field to `EditorStatus` in `Status.kt`. The history keeps it too, so add it to `HistoryEntry`, `showsTheSameAs()`, `toStatus()` and `toHistoryEntry()` in `History.kt`, and to the migration that creates a table.
2. Bump `@Database(version = ...)`, add a `Migration(old, new)` using `ALTER TABLE editor_status ADD COLUMN ...` (booleans as `0`/`1`), and register it via `addMigrations(...)`.
3. Add editor state, widget binding, restore logic, save logic, and UI in `Editor.kt` / `activity_editor.xml`: add the field to `EditorField`, report it from the widget listener with `restoreState.onEdited(...)`, put its value on the control in a `showX()` function, call that from the `restore(EditorField.X) { ... }` block and from `loadStatus()`, include it in `currentStatus()`, and call `updateScroller()` at the end of the control's listener so the live preview follows.
4. Add the Intent extra to `Intent.putStatus()` and `Intent.getStatus()` in `Status.kt`, and read it in `DisplayActivity`.
5. Add strings to the English file and to the file of every other locale, eight files in all; lint fails on one that is left out.
6. Add it to the backup file in `Backup.kt`: to `EditorStatus.fields()`, and to `Section.status()` and `Section.entry()` in `BackupFile.read()`, so that a backup holds it. Say so in `BackupFileTest`.
7. Bump `baseVersionCode`/`versionName` for a release, and write the changelog files of that release (see Build and test).

A setting of the editor alone, which nothing on display depends on (Live preview is the one), takes steps 2, 3, 5 and 6 only, and is not put on the controls from `loadStatus()`. It goes into `EditorStatus` and its migration, but not into `HistoryEntry`, `showsTheSameAs()` or the Intent extras: the history keeps what was on display, and this does not change it.

The font is the one setting that is a file of the user's. It took `FontStore`, the `font` columns of both tables, the `FONT_ID` extra, and `HistoryStore`, which keeps a font file while an entry or the editor uses it.

## Known issues and pitfalls

These are existing weaknesses; avoid making them worse and fix them when touching the relevant code:

1. **Save is still best-effort.** State is written from `onPause` on `NeonApplication.applicationScope`, so it survives the activity being destroyed, but it can be lost if the process is killed before the write lands. The save and the restore that follows a recreate are not ordered against each other either; in theory a recreate within a few milliseconds of `onPause` could read the previous state. Consider DataStore or synchronous writes if durability becomes important.
2. **Test coverage is thin.** `DisplayMathTest`, `EditorRestoreStateTest`, `HistoryEntryTest`, `HistoryStyleTest`, `ColorPickerTest`, `FontFilesTest`, `TextStyleTest` and `BackupFileTest` cover the scroll math, the restore/save rules, the history's comparisons and drawing rules, the color picker's tick and outline rules, the naming of font files, the four styles a text can have and the backup file; that logic is kept free of Android dependencies so it stays testable on the host. `ExampleUnitTest` and `ExampleInstrumentedTest` are still templates, and nothing exercises the activity lifecycles, the migrations, cutout handling, how line breaks render, the text box's live scrolling, the display's taps and swipes, the history screen, the color picker's dialog and grid, or picking a font file.
3. **Compose dependencies are unused.** The Compose BOM/UI dependencies and `ui/theme` files are template leftovers; do not build new screens with them unless explicitly requested.
4. **Hand-written migrations need verification.** When adding migrations, test upgrading from an older schema, keep SQL defaults compatible with Room's schema validation, and write booleans as `0`/`1`: the SQLite on API 28 and 29 (3.22) has no boolean constants and would store `false` as the text `'false'`. No schema is exported (`room.schemaLocation` is not set), so `MigrationTestHelper` cannot be used until one is.
5. **`ConstraintLayout` is not declared explicitly.** It is used in `activity_display.xml` but arrives transitively (via Material). If you refactor dependencies, add it explicitly to the version catalog/module.
6. **Do not put `android:inputType` on `display_text`, and let `updateEditorMode()` keep the box single-line for the preview in horizontal mode alone (`isSingleLine = preview && !verticalMode`).** `android:inputType="text"` makes a view single-line: line breaks are drawn as spaces (`SingleLineTransformationMethod`) and the keyboard offers no Enter key. This is why vertical mode could not show line breaks. The editor starts single-line from the XML and `updateEditorMode()` switches it; the display's text view has no input type at all.
7. **Never replace the editor box's background, and never `setBoxBackgroundMode()` on its frame.** The frame of the text field is the box's background, and Material puts it there once (see Live preview in the editor). The preview is drawn with the frame's own setters. Checks of the preview compare renders with those of a tree without the change: the first version drew the text 7% wider, which positions and sizes did not show.
8. **A big file has to be measured, not only read.** The first backup with a font put it on one line, and every check passed on fonts of a few hundred kilobytes; on the owner's phone a font of 21 MB was read for minutes. Measure with the size a user can really have (`aFontOfManyMegabytesIsReadInNoTime`, 22 MB), and never give the YAML library a long line.
9. **A backup with fonts is as large as the fonts.** A font of the user's own can be 20 MB and more, and base64 makes it a third larger. That is why the fonts are not ticked by default. Nothing is compressed.
10. **Auto-sizing text does not grow into a view's padding, and a row of a fixed height cuts a field.** Until 2026-12-23 the editor page broke at font scale 2.0: "Background" was cut, the cutout switch had no width left, and the text of the two dropdowns was drawn under its floating label. A `TextView` that auto-sizes counts its padding as room it may not use: with Material's padding above and below the text still in `App.OutlinedButton`, the sizing made every label smaller from font scale 1.3 on, not only a long one. The buttons are 48 dp high and center their text, so the style has no padding there. The two dropdown rows were of a fixed height, and from font scale 1.3 on the field inside was cut to it; they wrap their content now and keep their old height as a minimum, as the four `SwitchRow`s do. Where nothing was cut, the page is as it was, except that the orientation field of the East Asian languages is 1 dp taller at every scale, which its text needed all along.
