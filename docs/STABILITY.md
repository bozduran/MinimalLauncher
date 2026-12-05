# Stability: why the launcher can appear to freeze the phone

This records an investigation into the report *"sometimes the app gets stuck and I
can't do anything with the phone"*, what was changed in response, what was found but
deliberately left alone, and how to capture the next occurrence with evidence.

The launcher is the device's **HOME activity**, which changes the severity of every
failure below: a crash here is not "an app closed", it is "the phone has no home
screen".

---

## 1. What was actually found

Four defects were confirmed by reading the code and the resolved libraries. Three could
freeze or strand the device; all four are now fixed.

### 1.1 Duplicate `LazyColumn` keys crashed the home app — fixed

**Evidence.** `LaunchableMapper.map` deliberately keeps one entry per
**(package, profile)** pair, so the same package installed personally *and* in a work
profile appears twice — the code even documents that favorites are still keyed by
package alone. Both lists that render it used the package name as the item key:

```kotlin
items(apps, key = { it.packageName })   // DrawerScreen.kt, SettingsScreen.kt
```

Compose treats a repeated key as a programming error. Verified in the Compose version
this project resolves (`ui-android-1.7.5-sources.jar`),
`SubcomposeLayout.subcompose()` contains:

```kotlin
require(itemIndex >= currentIndex) {
    "Key \"$slotId\" was already used. If you are using LazyColumn/Row please make " +
        "sure you provide a unique key for each item."
}
```

This is thrown from the **measure pass**, not from composition, so no composable can
catch it and it propagates straight out of the frame callback and kills the process.
Because the two duplicates sort adjacently by label, it fires as soon as that pair is
scrolled into view — which is exactly the "sometimes" in the report.

**Why that is worse than a crash.** The platform marks a process *bad* after a second
crash within two minutes (`AppErrors` / `MIN_CRASH_INTERVAL`) and then refuses to
restart it from a background start. For a HOME app it only clears the preferred-home
preference; it does **not** switch to another installed launcher. The result is a
device with no home screen until the user finds another way in.

**Fix.** `AppInfo.listKey` (`"<package>#<profile>"`) is now the list key, and both
lists use it. `AppInfoListKeyTest` pins the property, including the mapped list that
contains a genuinely duplicated package.

### 1.2 An app enumeration that never answers wedged the launcher — fixed

**Evidence.** The app list came from `LauncherApps.getActivityList` /
`PackageManager.queryIntentActivities`, awaited as:

```kotlin
withContext(ioDispatcher) { appRepo.loadApps() }
```

These are **binder calls, and binder calls have no timeout of their own**. Reading a
work profile's activities blocks until that profile's package manager answers, which on
a profile that is broken, mid-provisioning or in quiet mode can be a very long time.
`withTimeout` cannot rescue this shape: a cancelled coroutine waits for its child
block, so cancelling the caller still waits for the blocking call to return.

The consequence is not an ANR — the work is off the main thread — it is worse in a
quieter way: the app list never resolves, so the drawer is empty and the home screen
shows the "no favorites" onboarding copy **forever**, with no retry. On a device where
this is the only home screen, that is "I can't do anything with the phone".

**Fix.** The enumeration now runs on its own `enumerationScope` and is merely *awaited*
under a deadline:

```kotlin
val enumeration = enumerationScope.async { appRepo.loadApps() }
withTimeoutOrNull(appListTimeoutMs) { enumeration.await() }
```

On expiry the wait is abandoned (the call is left to finish on its own), the last known
good list stays on screen, the failure is recorded, and the home error hint becomes a
**tap-to-retry** control. The 5 s deadline matches the platform's input-dispatch ANR
budget: past that the user is already looking at an unresponsive screen.

`LauncherViewModelTest` covers the never-answering load, the recovery on the next
successful load, and the fact that a slow-but-answering load is not abandoned early.

### 1.3 Back was intercepted unconditionally — fixed

`BackHandler(enabled = true)` at the root of the launcher pre-empts everything
downstream: the IME's own back handling (the drawer auto-opens the keyboard, so Back is
the user's way to dismiss it) and the system's predictive back-to-home animation. A
launcher that swallows Back while a keyboard covers the screen is indistinguishable
from a frozen one.

The pure rule in `BackNavigation.decide` is unchanged; the handler is now **enabled only
when there is something to dismiss** (`CloseSettings` / `GoToHomePage`) and Back is left
to the platform on the home page. A HOME activity is not finished by the platform's
default back handling, which is what the old always-on handler was there to prevent.

### 1.4 Nothing recorded *why* a previous run ended — fixed

An intermittent freeze is gone by the time anyone looks. The platform keeps the answer:
`ApplicationExitInfo` records why the last process died and, for an ANR, keeps the
trace the system captured. `AndroidProcessExitReporter` now reads
`ActivityManager.getHistoricalProcessExitReasons` on the next start (API 30+; a no-op
below that) off the main thread, and logs hostile exits — ANR, crash, native crash, low
memory, excessive resource usage — at **error** level so they survive into a release
build's logcat, together with the head of the ANR trace (the part that names the blocked
main thread).

```bash
adb logcat | grep MinimalLauncher/process-exit
```

`ProcessExitReasonsTest` pins the reason classification.

---

## 2. Found, understood, deliberately not changed

| Item | Why it is left alone |
| --- | --- |
| `LaunchThemeStore` reads `SharedPreferences` on the main thread in `onCreate` | The launch window must match the saved theme *before* the first frame, so a synchronous read is intrinsic. The file is tiny and read once per process. StrictMode (below) will keep it honest. |
| `enableEdgeToEdge` is called a second time on every palette change | Needed so system-bar icons stay readable when the user switches light/dark at runtime. There is a known platform issue where `enableEdgeToEdge` also alters `windowSoftInputMode`, so repeated calls are worth watching, not removing. |
| The drawer's auto-focus retry (`withFrameNanos` + `requestFocus`, twice) | Plausible IME/recomposition interplay, but not reproducible without a device. See §4.2 — this is the first feature to cut if it is implicated. |
| `PACKAGE_ADDED/REMOVED/CHANGED/REPLACED` receivers | They do not cover other profiles, which is why the `PackageManager` fallback exists. `LauncherApps.registerCallback` is the correct API for a launcher and would remove both the fallback and that gap; see §4.4. |
| The receiver does no work in `onReceive` | It only `trySend`s; enumeration is debounced and off the main thread. This is already the recommended shape (the 10 s broadcast budget is not spent). |

---

## 3. Capturing the next freeze

### 3.1 Cheapest first: the launcher's own report

The next launch after a hostile exit logs it. This is the only source that works
without a computer attached:

```bash
adb logcat -d | grep -E "MinimalLauncher/(process-exit|app-list-load|uncaught)"
```

### 3.2 Platform evidence, in increasing order of effort

```bash
# 1. Was there an ANR or a crash? (works without root)
adb logcat -b events -d | grep -E "am_anr|am_crash|am_proc_died|am_kill|am_wtf"

# 2. The persisted ANR/crash record (tag is data_app_anr for a sideloaded launcher)
adb shell dumpsys dropbox --print | grep -i -B2 -A40 data_app_anr

# 3. Process/ANR state, and which process currently is home
adb shell dumpsys activity processes | grep -i -A20 minimallauncher

# 4. The raw traces (needs root or an eng build)
adb shell ls /data/anr && adb pull /data/anr/

# 5. Everything at once
adb bugreport ~/bugreport
```

### 3.3 Reading the main thread's stack

Find the thread named `main` and read its state and lowest frames:

- ends in `Looper.loop` / `ActivityThread.main` with **`nativePollOnce`** → the thread
  is *idle*, which for an input-dispatch ANR points at a leaked sync barrier or
  off-main-thread View access, not at app code. Check for view work outside the main
  thread.
- **`Blocked` / `waiting to lock <addr> held by thread N`** → lock contention between
  the main thread and another thread.
- **Binder frames** (`android.os.BinderProxy.transact`, `IPackageManager`,
  `LauncherApps`) → a synchronous binder call spent the budget. This is the shape §1.2
  defends against.
- `handleBindApplication` / `handleCreateService` / `ContentProvider$Transport.query`
  → slow cold start, service or provider.

Compare with the `am_anr` event's timestamp and note that all platform timeouts are
multiplied by `Build.HW_TIMEOUT_MULTIPLIER`.

### 3.4 Turn StrictMode on while debugging

Not enabled by default. If you are chasing a freeze in a debug build, add to
`MainActivity.onCreate`:

```kotlin
StrictMode.setThreadPolicy(
    StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build(),
)
```

It will flag disk and network work on the main thread — including the intentional
`SharedPreferences` read in §2 — as `StrictMode policy violation` in logcat.

---

## 4. Robustness options that cost a feature

Each of these removes something a user can see, so each is a product decision. §4.2,
§4.3 and §4.5 were approved and are **implemented**; §4.1, §4.4 and §4.6 remain
proposals.

### 4.1 Remove single-match auto-launch (still a proposal)

Today, typing a query that narrows to exactly one app opens it automatically after a
350 ms pause. It is the launcher's most surprising behaviour: a typo can start an app,
and it is the only path that opens something without a deliberate tap. Removing it
deletes a whole class of "it did something on its own" reports and one coroutine in the
ViewModel. Cost: search needs an explicit Enter or tap.

### 4.2 Remove drawer auto-focus and the automatic keyboard — implemented

The drawer used to request focus — and therefore raise the IME — every time it became
the active page, through a two-attempt `withFrameNanos` retry that reported failure
through `LauncherViewModel.onSearchFocusFailed`. Focus requests, an animating IME inset,
`imePadding` on the drawer, `adjustResize` and a nested vertical scroll all interacted
in that one path.

The retry loop, the `FocusRequester`, the `LocalSoftwareKeyboardController`, the
`onSearchFocusFailed` seam and its tests are gone. `SearchField` no longer accepts a
focus requester at all, so there is nowhere for auto-focus to come back from. Tapping
the field focuses it and raises the keyboard, as every other Android list does. Cost:
one extra tap to search.

### 4.3 Remove live font switching — implemented

Nine typeface families shipped (~8 MB), each loaded through
`FontFamily(Font(FontVariation.Settings(...)))`, with the picker iterating all of them in
the settings list. The picker, the `AppFonts` registry, `fontFamilyFor`, the `fontKey`
setting (repository → DataStore → `LauncherUiState` → ViewModel → settings screen) and
the 14 non-selected `.ttf` files are gone. One face remains: **Tinos**, per the owner's
choice, applied to every text node. The 38 colour palettes are plain integers and stay.

Tinos is a **serif** (this is the aesthetic change the owner chose over the previous
monospace), published as two static weights — Regular and Bold — so `Light` and
`Medium` resolve to the nearest cut and the clock looks slightly heavier than it would
with a variable family. It sets Greek, which is why it beats Geist Mono here: the Greek
locale renders in the launcher's own face, and `tools/fetch-fonts.py --check` asserts
that coverage.

### 4.4 Replace package broadcasts with `LauncherApps.registerCallback` (still a proposal)

Correctness, not only cost: `PACKAGE_*` broadcasts are not delivered for other
profiles, which is the gap the `PackageManager` fallback papers over.
`LauncherApps.Callback` reports per-profile add/remove/change and would let the fallback
be restricted to API < 30. Cost: a small refactor of `PackageChangeSource`.

### 4.5 Replace the vertical pager with an explicit control — implemented

The drawer used to be reached only by swiping up, which nested a vertically scrolling
`LazyColumn` inside a vertical pager — the one layout in the app that throws
`IllegalStateException` at measure time if an ancestor ever supplies unbounded height.
The gesture was also the only route to the drawer with no accessible equivalent: if the
drawer could not be swiped, it could not be opened.

Navigation is now explicit state (`drawerOpen`) in `LauncherRoot`, and:

- the home screen's `↑ apps` label became a real **apps** control — clickable, 48 dp
  touch target, `Role.Button`, content description — which is also what the
  "…and N more" row already used;
- the drawer carries its own **‹** control, mirroring settings, and Back, the control
  and the Home button all close it;
- `BackAction.GoToHomePage` became `CloseDrawer` and `decide` takes a `Boolean` instead
  of a page number, so the rule says what it means;
- `DrawerScreen` lost its `active` parameter entirely: it is composed only while open,
  so leaving the screen disposes the app-menu `Dialog` and its state without a
  `LaunchedEffect`;
- `rememberCoroutineScope` went with the animations.

The drawer reopens at the top of the list rather than remembering its scroll offset —
`onReturnToHome()` already resets the search, and a fresh list is the simpler state. The
swap is instant rather than animated. Cost: the signature gesture.

Absorbing configuration changes means the process keeps running with state that was
computed for the old configuration. Letting the HOME activity recreate on a
configuration change is cheap (the manifest already declares `stateNotNeeded="true"`,
so recreation is known to be safe) and removes a class of stale-measurement bugs. Cost:
a brief flicker on rotation/theme change.

---

## 5. Safe mode for the crash loop — implemented

The dangerous platform behaviour in §1.1 is that **a second crash within two minutes
makes the process bad and it is then not restarted from the background**, leaving the
device with no home screen. The post-mortem reporter from §1.4 detects that condition,
and the next launch now acts on it.

**Detection.** `SafeMode.isRequired(now, hostileExitTimestamps)` is true when any
hostile exit — ANR, crash, native crash, low memory, excessive resource usage — is
inside `WINDOW_MS` (two minutes, the platform's own `MIN_CRASH_INTERVAL`). It is pure
and pinned by `SafeModeTest`, including the exact boundary and a clock that moved
backwards.

**What it does.** The launch after such an exit renders **the home screen only**:

- no drawer, and therefore no `LazyColumn` — the largest surface that can crash, and
  where the duplicate-key defect lived, is simply not composed;
- no search field, so no IME, no focus request and no `imePadding` interaction;
- no auto-launch;
- the favourites and the clock still work, so the phone remains usable;
- Settings stays reachable by long-press, because the user may need to hand the home
  role to another launcher;
- a banner at the top — *"safe mode — home screen only, tap to restore"* — restores the
  full launcher immediately.

**Why it self-clears.** Seeding comes from the previous process's exits, and nothing is
persisted. A degraded launch that does not crash ends with an ordinary exit, so the
*next* launch is full-featured on its own. There is no flag for the user to find and no
state to get stuck in.

**Why the exit query is the one thing on the main thread.** Safe mode decides what may
be composed at all, so it has to be known before the first frame. It is a single local
binder call over a short list — categorically different from the app enumeration in
§1.2, which is unbounded and stays on `enumerationScope`. Reading the ANSI trace behind
the exits is *not* needed for the first frame and remains on `Dispatchers.IO`.

**Not verified.** Everything about the behaviour *during* a crash loop needs a device:
that the mode is entered, that it survives long enough for the user to tap the banner,
and that the second crash is actually prevented. Unit tests cover only the decision.

---

## 6. Verification status

- **259 JVM unit tests pass.** Net new tests from this work are positive
  (`AppInfoListKeyTest`, `ProcessExitReasonsTest`, `SafeModeTest`, load-timeout and
  degraded-mode tests), offset by the tests deleted with the features they covered
  (the font registry, auto-focus reporting, and the page-numbered Back rules).
  `./gradlew :app:testDebugUnitTest`.
- **`./gradlew :app:lintDebug` passes with 0 errors** — the project promotes
  `MissingTranslation`, `UnusedResources`, `HardcodedText` and `ObsoleteSdkInt` to
  errors, so the new strings, the font resource and the API-30 code path are all
  covered by that run. (`NewApi` caught `getTraceInputStream` before the
  `@RequiresApi` annotation was added; `UnusedResources` caught the now-dead
  `selected_symbol` glyph after the font picker was removed.)
- **Nothing here is verified on a physical device.** The instrumented suite now runs
  on an API 30 emulator in CI and passes (10 tests, ~35 s), which covers the tap
  targets, both Back controls, the theme swatches and the custom action that opens
  Settings. Still unverified without real hardware:
  - that Back now reaches the platform on the home page (and that the platform does not
    finish a HOME activity);
  - that 5 s is long enough for a real enumeration on a slow device with profiles;
  - that safe mode is entered after a real ANR and that the banner is interactive
    during a crash loop;
  - that the post-mortem report appears in logcat after a real ANR;
  - that Tinos renders the whole UI, including its weights, on a real device.

  The emulator has no accessibility service, so TalkBack's actual announcements stay
  unverified — the suite can prove the semantics exist and fire, not how they sound.

### Files changed

| File | Change |
| --- | --- |
| `data/AppInfo.kt` | `listKey` — the unique `LazyColumn` key |
| `data/AppRepository.kt` | `AppListLoadTimeoutException` |
| `data/ProcessExitReporter.kt` | **new** — `ProcessExitReasons`, `SafeMode`, `ProcessExitReporter`, `AndroidProcessExitReporter` |
| `ui/LauncherViewModel.kt` | bounded enumeration, `publishLoadFailure`, timeout constant, font plumbing removed |
| `ui/MainActivity.kt` | safe mode, post-mortem reporting, gated `BackHandler`, explicit drawer state |
| `ui/HomeScreen.kt` | nullable `onOpenDrawer`, banner slot, tap-to-retry hint, apps control |
| `ui/HomeFavoritesLayout.kt` | `reserveOverflowRow` — degraded mode spends the row on an app |
| `ui/BackNavigation.kt` | `CloseDrawer` replaces page-numbered `GoToHomePage` |
| `ui/DrawerScreen.kt` | explicit `onBack`, auto-focus removed, unique item keys |
| `ui/SettingsScreen.kt` | font picker removed, unique item keys |
| `ui/Common.kt` | `SearchField` no longer accepts a `FocusRequester` |
| `ui/theme/Type.kt` | single face (Tinos), no registry |
| `ui/theme/Theme.kt` | no font parameter |
| `data/SettingsRepository.kt`, `data/DataStoreSettingsRepository.kt` | `fontKey`/`setFont` removed |
| `res/font/` | 15 faces → `tinos_regular.ttf`, `tinos_bold.ttf` |
| `licenses/` | 9 OFL files → `Tinos-OFL.txt` |
| `tools/fetch-fonts.py` | fetches Tinos only, asserts Greek coverage |
| `res/values/strings.xml`, `res/values-el/strings.xml` | `home_tap_to_retry`, `safe_mode_banner`, `apps_label`, `cd_open_drawer`, `cd_close_drawer`; `home_open_drawer`, `settings_section_font`, `selected_symbol` removed |
| `test/.../AppInfoListKeyTest.kt`, `ProcessExitReasonsTest.kt`, `SafeModeTest.kt` | **new** |
| `test/.../LauncherViewModelTest.kt`, `HomeFavoritesLayoutTest.kt`, `BackNavigationTest.kt`, `DataStoreSettingsRepositoryTest.kt`, `TranslationParityTest.kt` | updated for the removed features |
| `test/.../AppFontsTest.kt` | deleted with the font registry |
| `README.md`, `docs/ARCHITECTURE.md` | navigation and font sections rewritten |
