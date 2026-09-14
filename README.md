# Minimal — a text-only Android launcher

A minimalist home screen: clock + date, your favourite apps as plain text, and a
drawer that lists every app by name with fast, Greek-aware search. Built
with Kotlin + Jetpack Compose, styled with Tinos, and themeable with 38
built-in colour schemes.

## Features

### Home screen
- Large clock with the date underneath. The date capitalises its first letter so
  it reads naturally in Greek and other locales.
- Favourite apps listed as plain text, in the order you add them.
- Tap the time to open the clock app; tap the date to open the calendar.
- Tap **apps** — or the "…and N more" row when favourites overflow — to open the
  drawer. No gesture is required.
- Long-press anywhere to open **Settings**.

### Drawer
- Opened from the home screen's **apps** control; closed by Back, the drawer's own
  **‹** control, or the Home button.
- Search box. Tap it to focus it and open the keyboard; nothing focuses it for you.
- **Greek-aware search:** case- and accent-insensitive, working in Greek and
  Latin alike — `αθηνα` matches `Αθήνα`, `cafe` matches `Café`. The Greek final
  sigma (`ς`/`σ`) is folded too.
- **Single-result auto-launch:** when your query narrows to exactly one app, it
  launches automatically (after a short debounce so it never fires mid-word).
  Pressing the keyboard's **Search/Enter** key launches the top result at once.
- Full app list otherwise, alphabetical, names only.
- **Long-press an app** for: add/remove favourite, hide, app info, uninstall.

### Settings
- **Theme picker:** 38 schemes (Warm Dark, Paper, Tokyo Night, Nord, Gruvbox,
  Dracula, Catppuccin, Rosé Pine, Solarized, and many more — light and dark).
  Tap a swatch to apply it instantly; the choice is saved.
- 12h / 24h clock toggle.
- "Set as default launcher" button.
- Pick favourites (tap the star); hide / unhide apps.

### Under the hood
- **Live app list:** installs, uninstalls, and updates appear immediately via a
  package-change broadcast receiver — no manual refresh, no need to leave the app.
- **Tinos** is bundled (OFL licence in `/licenses`) and applied globally,
  including Greek glyphs.
- **Edge-to-edge** with transparent system bars; the status/navigation icon
  colour flips automatically so it stays readable on both light and dark themes.
- Pressing Home (or leaving the drawer) clears the search and returns to the home
  screen.

## How to build
1. Open the `MinimalLauncher` folder in **Android Studio** (Ladybug or newer).
2. Let it sync — it downloads the Gradle 8.9 wrapper and dependencies on first run.
3. Run on a device or emulator (minSdk 26 / Android 8.0+).
4. Press the system Home button and choose **Minimal**, or use Settings →
   "set as default launcher".

> If install fails with `INSTALL_FAILED_USER_RESTRICTED` (common on Xiaomi /
> MIUI / HyperOS), enable **Install via USB** in Developer options.
>
> Command line: once Android Studio has generated the Gradle wrapper jar you can
> also run `./gradlew assembleDebug`.

## Project layout
```
app/src/main/
├── AndroidManifest.xml          # HOME intent-filter makes it a launcher
├── java/com/example/minimallauncher/
│   ├── data/                    # interfaces + Android-backed implementations
│   │   ├── AppInfo.kt           # one launchable app; package name is the identity
│   │   ├── AppListOrdering.kt   # one entry per package, locale-collated  (pure)
│   │   ├── AppRepository.kt     # interface
│   │   ├── PackageManagerAppRepository.kt
│   │   ├── SettingsRepository.kt# interface
│   │   ├── DataStoreSettingsRepository.kt   # favourites, hidden, 24h, theme
│   │   ├── AppChangeSource.kt   # interface + package/locale broadcast receiver
│   │   ├── LauncherGateway.kt   # interface + intents (launch/info/uninstall/…)
│   │   ├── AppLogger.kt         # failure + tracing seam
│   │   └── TextNormalizer.kt    # Greek + Latin accent/case folding  (pure)
│   └── ui/
│       ├── MainActivity.kt      # Home/Drawer/Settings state, edge-to-edge, Back
│       ├── LauncherViewModel.kt # all state + all side effects
│       ├── LauncherViewModelFactory.kt  # the one place dependencies are chosen
│       ├── LauncherAction.kt    # typed outgoing actions + failure messages
│       ├── ClockFormatter.kt    # 12/24h + locale date formatting  (pure)
│       ├── HomeFavoritesLayout.kt  # how many favourites fit the height  (pure)
│       ├── HomeScreen.kt        # clock, date, favourites
│       ├── DrawerScreen.kt      # search, app list, auto-launch
│       ├── SettingsScreen.kt    # theme picker, toggles, favourites/hidden
│       ├── Common.kt            # shared SearchField + helpers
│       └── theme/
│           ├── Color.kt         # LauncherPalette, all 38 themes, colour accessors
│           ├── Theme.kt         # maps the active palette onto a Material scheme
│           ├── Dimens.kt        # spacing/size tokens
│           └── Type.kt          # Tinos, typography + AppTextStyles
├── res/values/strings.xml       # all user-visible text
├── res/values-el/strings.xml    # Greek translation
└── res/font/                    # JetBrains Mono + 8 optional Greek-capable faces
                                #   (re-fetch with tools/fetch-fonts.py --check)
app/src/test/                    # 243 JVM tests — no Robolectric, no device
```

See [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) for the layering rules, the
concurrency model and — deliberately — what was *not* built and why.

## Testing
```bash
./gradlew testDebugUnitTest        # 252 JVM tests
./gradlew lintDebug                # lint is blocking
./gradlew assembleDebug assembleRelease
```
Everything runs on the JVM. Compose UI behaviour, Activity lifecycle wiring,
broadcast delivery and backup/restore need a device and are tracked in
[`USER_STORIES.md`](USER_STORIES.md) (QA-3).

## Diagnostics

Everything goes through one seam, `data/AppLogger.kt`, behind a single tag
prefix, so one filter reaches it all:

```bash
adb logcat -s 'MinimalLauncher/*:V'               # everything
adb logcat -s 'MinimalLauncher/lifecycle:D'       # cold start, Home presses
adb logcat -s 'MinimalLauncher/app-list-load:I'   # app counts and reload times
adb logcat -s 'MinimalLauncher/*:W'               # handled failures only
```

`record(...)` — a failure that was handled rather than propagated — is written in
every build. Tracing (`debug` and `info`) explains what the launcher did and is
gated behind `BuildConfig.DEBUG` in `LogcatAppLogger`, so a release build stays
quiet. R8 does not remove `android.util.Log` calls by itself; the gate is what
does it, which is why it is a flag rather than a ProGuard rule.

Tags in use: `lifecycle`, `startup`, `reload`, `app-list-load`,
`app-enumeration`, `package-changes`, `search`, `launcher-gateway`,
`settings-write`, `settings-store`, `ui`, `uncaught`.

Tests assert against the recording logger in `testutil/Fakes.kt`, never against
logcat — `records` holds failures, `traces` holds everything else.

## Customising
- **Colours / themes:** every theme lives in `ui/theme/Color.kt`. Each is built
  from seven base colours (bg, surface, border, text, text-2, accent,
  accent-soft); the rest are derived with the same `color-mix` maths as the source
  CSS. Add a new `ThemeOption(...)` to the `AppThemes` list and it appears in the
  picker automatically.
- **The colour names** used across the UI (`Bg`, `Accent`, `TextPrimary`, …) are
  composable accessors that read the currently selected theme, so screens never
  reference a fixed colour.
- **Fonts:** `ui/theme/Type.kt` holds the `AppFonts` registry. Add a
  `FontOption(...)` for a family already in `res/font` and it appears in the
  picker automatically — `fontFamilyFor(key)` resolves the stored key, falling
  back to JetBrains Mono for anything unknown. The eight optional faces are the
  unmodified Google Fonts builds and every one of them sets Greek, because
  `values-el` is a supported locale. Check that before adding a family — a
  specimen page will happily show you Greek that the font does not have, since
  the browser substitutes a fallback. `tools/fetch-fonts.py --check` fails if a
  shipped family cannot set the Greek alphabet, and the same script
  re-downloads the payload, which is the single largest thing in the APK.
- **Font sizing** lives in `AppTextStyles`, whose entries read
  `LocalLauncherFontFamily` — so every screen is restyled by the picker without
  a single call site knowing about fonts.

## Releasing

**Version scheme.** `versionCode = major * 10_000 + minor * 100 + patch`, so
`1.2.3` is `10203`. Bump `versionCode` and `versionName` **together**:
`BuildVersionTest` asserts they agree, so a mismatch fails the test suite instead of
being discovered when Play rejects the upload. `minor` and `patch` must stay below
100 for the encoding to be unambiguous (the test enforces that too).

**Release builds** enable R8 and resource shrinking (~15 MB debug → ~5.8 MB
release) and read signing credentials from `keystore.properties` (gitignored).
Roughly 3 MB of the release APK is the bundled typefaces: the nine families are
~8 MB on disk and stored deflated, so they compress by about 40%. They are the
single largest item in the APK after the Compose runtime, and dropping families
(or falling back to Google Fonts' subsetted web builds) is the lever if that
ever needs to shrink. Without a `keystore.properties` file the release build
still runs so R8 can be verified, but produces an unsigned artifact.

**Before distributing, the `applicationId` must change.** It is currently
`com.example.minimallauncher`, and `com.example.*` is reserved by Google Play. This
is deliberately left as a decision rather than guessed at:

- choose an id on a domain you control (e.g. `dev.yourdomain.minimallauncher`);
- it makes the app a *different* app to the platform, so existing installs become a
  fresh install and their DataStore settings (favourites, hidden apps, theme) are
  **not** migrated automatically. Either accept that, or add an explicit migration
  before releasing under the new id;
- `namespace` can stay as it is — it only names the generated `R`/`BuildConfig`
  classes, so it does not have to follow the application id.

## Possible next steps
- Drag-to-reorder favourites (currently shown in the order added).
- Per-app rename / alias.
- Hidden-apps unlock (reveal a hidden app only by typing its exact name).
- Home gestures (swipe-down for notifications, double-tap to lock).
- Work-profile / multi-user apps via `LauncherApps`.
- Remaining backlog items are tracked in [`USER_STORIES.md`](USER_STORIES.md); the
  known gaps are the device-only tests (QA-3), on-device backup restore (DATA-4)
  and an R8 release smoke test (PERF-2).