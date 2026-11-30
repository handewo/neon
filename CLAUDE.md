# CLAUDE.md

Guidance for AI coding agents working in this repository.

## Project overview

**Neon** (`com.github.handewo.neon`) is a small, offline Android app that scrolls text across the full screen like a neon sign. It is published on F-Droid.

- Ad-free, no analytics, and **no Android permissions** (do not add any).
- Single Gradle module: `:app`.
- Two activities, plain XML views (AppCompat/Material Components). Compose is enabled in the build but **not used at runtime**.
- User settings are stored in a local Room database; the display state is passed to the display activity through Intent extras.
- Supported locales: English (`values/`) and Simplified Chinese (`values-zh-rCN/`).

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

- No CI configuration exists; run the checks locally.
- Release builds have no signing config, so `assembleRelease` produces an unsigned APK. F-Droid builds from source.
- `versionCode`/`versionName` live in `app/build.gradle.kts`; bump both for a release.
- Dependency versions are managed in `gradle/libs.versions.toml` (version catalog). Prefer adding dependencies there.
- Toolchain: Gradle 8.9, AGP 8.7.3, Kotlin 2.0.0, KSP 2.0.0-1.0.22, minSdk 28, compile/targetSdk 34, Java/Kotlin target 11.

## Architecture

### Runtime flow

1. `EditorActivity` (launcher, `Editor.kt`) shows the editor/preview, loads the saved `EditorStatus`, and binds all controls.
2. Pressing **Display** starts `DisplayActivity` with Intent extras (font size, colors, speed, shadow, orientation, cutout, vertical mode, max line).
3. `DisplayActivity` (`Display.kt`) renders the text fullscreen and starts an infinite `ObjectAnimator`:
   - Horizontal mode: `translationX` from screen width to `-textWidth`.
   - Vertical mode: text is measured with `StaticLayout`; `maxLine` sets the height of the scrolling viewport (number of visible lines), and the full text scrolls through it via `translationY`.
   - `LinearInterpolator`, `INFINITE`/`RESTART`.
4. `Status.kt` contains the Room `EditorStatus` entity, DAO, database, and migrations. There is only **one row, with `id = 1`**.

### Persistence

- Database: `editor_database`, schema version **6**, built in `AppDatabase.getDatabase()`.
- `EditorStatusDao` exposes `save` (`INSERT ... REPLACE`) and `getLastStatus()` (`WHERE id = 1`).
- The editor restores from the DB in `onCreate` inside `lifecycleScope.launch`, and saves in `onPause`.
- Migrations `MIGRATION_1_2` … `MIGRATION_5_6` are hand-written and registered in `AppDatabase`. Never bump `@Database(version = ...)` without adding and registering a migration.

### Intent contract (must stay in sync between `Editor.kt` and `Display.kt`)

| Key | Type | Meaning |
| --- | --- | --- |
| `NEON_TEXT` | String | Text to scroll |
| `FONT_SIZE` | Int | Text size in sp |
| `FONT_COLOR` | Int | ARGB font color (also used for shadow/glow) |
| `BG_COLOR` | Int | ARGB background |
| `SPEED` | Long | 5–2000; **higher = faster** |
| `CUTOUT` | Boolean | Draw into display-cutout area |
| `SHADOW` | Float | Shadow radius (glow strength) |
| `ORIENTATION` | Int | 0 = unchanged, 1 = portrait, 2 = landscape, 3 = reverse portrait, 4 = reverse landscape |
| `VERTICAL_MODE` | Boolean | Scroll vertically instead of horizontally |
| `MAX_LINE` | Int | Number of visible lines in the vertical viewport (1–30) |

Speed mapping in `DisplayActivity`: `duration = (20450 - speed * 10).coerceIn(100, 60000)` ms. This is intentionally inverted (larger slider value = shorter duration = faster scroll).

### Fullscreen / cutout / orientation

- `DisplayActivity` hides system bars via `WindowInsetsControllerCompat` and uses immersive behavior.
- `window.attributes.layoutInDisplayCutoutMode` is `ALWAYS` on API 30+ and `SHORT_EDGES` on API 28–29.
- When the cutout switch is off, an `OnApplyWindowInsetsListener` pads the content root by the display-cutout safe insets.
- `startScrolling()` runs after layout and uses the padded content-root dimensions, so cutout size is measured once and not subtracted twice.
- Orientation is requested with `requestedOrientation` based on the `ORIENTATION` extra.

## File map

```
app/src/main/java/com/github/handewo/neon/
  Editor.kt      Editor UI, control bindings, DB restore/save, Intent construction
  Display.kt     Fullscreen scrolling activity, cutout/orientation/insets, animation
  Status.kt      Room entity, DAO, database, and migrations
  ui/theme/      Unused Jetpack Compose theme template files (do not assume Compose UI)

app/src/main/res/
  layout/activity_editor.xml    Editor screen (ScrollView + RelativeLayout)
  layout/activity_display.xml   Fullscreen HorizontalScrollView + ConstraintLayout
  values/strings.xml            English strings
  values-zh-rCN/strings.xml     Simplified Chinese strings
  values/arrays.xml             Orientation dropdown options
  values/themes.xml, style.xml  App themes (Material3 DayNight / fullscreen display)
  xml/                          Backup/data-extraction rules

metadata/                       F-Droid listing (descriptions, screenshots, icon)
gradle/libs.versions.toml       Version catalog
```

## Conventions

- Kotlin official style, 4-space indentation, no semicolons. XML resources use `snake_case` IDs.
- All user-visible text must be a string resource and added to **both** `values/strings.xml` and `values-zh-rCN/strings.xml`.
- Use `dp` for layout dimensions in new code (some existing XML incorrectly uses `sp` for heights/margins).
- Keep the existing pattern: `AppCompatActivity` + `setContentView(...)` + `findViewById`; use `lifecycleScope` for Room calls.
- Use Material Components (`com.google.android.material.*`), not new Compose UI. `NeonTheme`/`Color.kt`/`Type.kt` are leftover templates.
- Keep the app free of permissions, ads, analytics, and network calls.
- When changing display behavior, update the editor UI, `EditorStatus`, the Intent extras, and `DisplayActivity` together.
- Preserve the single-row (`id = 1`) database model unless intentionally redesigning persistence.

### Recipe: adding a persisted display setting

1. Add the field to `EditorStatus` in `Status.kt`.
2. Bump `@Database(version = ...)`, add a `Migration(old, new)` using `ALTER TABLE editor_status ADD COLUMN ...`, and register it via `addMigrations(...)`.
3. Add editor state, widget binding, restore logic, save logic, and UI in `Editor.kt` / `activity_editor.xml`.
4. Add the Intent extra in `EditorActivity` and read it in `DisplayActivity`.
5. Add strings to both locale files.
6. Bump `versionCode`/`versionName` for releases.

## Known issues and pitfalls

These are existing weaknesses; avoid making them worse and fix them when touching the relevant code:

1. **Save is still best-effort.** State is written from `onPause` via `lifecycleScope`, which is good for normal backgrounding/rotation but can be cancelled if the activity is destroyed immediately. Consider an application-scoped coroutine or ViewModel/DataStore if durability becomes important.
2. **Tests are placeholders.** `ExampleUnitTest` and `ExampleInstrumentedTest` only contain template assertions; there is no coverage of animation math, viewport sizing, migrations, or cutout handling.
3. **Compose dependencies are unused.** The Compose BOM/UI dependencies and `ui/theme` files are template leftovers; do not build new screens with them unless explicitly requested.
4. **Hand-written migrations need verification.** When adding migrations, test upgrading from an older schema, keep SQL defaults compatible with Room's schema validation, and ensure booleans use `0`/`1` where needed for older SQLite versions.
5. **`ConstraintLayout` is not declared explicitly.** It is used in `activity_display.xml` but arrives transitively (via Material). If you refactor dependencies, add it explicitly to the version catalog/module.
