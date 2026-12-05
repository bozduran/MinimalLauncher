# Minimal Launcher — Security Audit

**Target:** `com.example.minimallauncher` (Minimal Launcher)
**Revision audited:** `c246626` (`feat(logging): trace the launcher's flows…`), working tree clean
**Platform:** Android, `minSdk 26`, `targetSdk 35`, `compileSdk 35`, Java/Kotlin 17
**Artifacts inspected:** source, `AndroidManifest.xml`, merged debug/release manifests, built debug + release APKs, `gradle/libs.versions.toml`, Gradle/CI configuration
**Date:** 2026-09-13
**Status:** Read-only audit. No application code was modified.

---

## 1. Scope, method and threat model

### 1.1 What was reviewed

| Area | Evidence |
|---|---|
| Manifest & component exposure | `app/src/main/AndroidManifest.xml`; merged manifests under `app/build/intermediates/merged_manifest/{debug,release}/`; `aapt2 dump badging` on the release APK |
| IPC / intents | `data/LauncherGateway.kt`, `data/SystemScreenTargets.kt`, `data/AppChangeSource.kt`, `ui/MainActivity.kt` |
| Persistence & data at rest | `data/DataStoreSettingsRepository.kt`, `ui/theme/LaunchTheme.kt`, `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml` |
| App enumeration / profiles | `data/LaunchableSource.kt`, `data/LaunchableMapper.kt`, `data/AppInfo.kt`, `ui/LauncherViewModel.kt` |
| Logging & error handling | `data/AppLogger.kt` and every `logger.*` call site |
| Build / signing / supply chain | `app/build.gradle.kts`, `gradle/wrapper/gradle-wrapper.properties`, `settings.gradle.kts`, `.github/workflows/ci.yml`, `tools/fetch-fonts.py`, `.gitignore` |
| Secrets | Working tree + full `git log --all -p` history scan |
| Dependencies | `gradle/libs.versions.toml`, resolved `sdkDependencies.txt`, lint report, CVE/advisory research (see §5) |
| Static analysis | Existing `lintDebug` report (`0 errors, 55 warnings`) |

### 1.2 Method

1. Read every source file in `app/src/main` and the build/CI configuration.
2. Inspected the **merged** manifests and the **built APKs**, not just the source manifest, so injected components (androidx/provider/receiver) and variant-specific components were included.
3. Ran `aapt2 dump badging` and `apksigner verify` on the release artifact to confirm the shipped surface and signing state.
4. Grep sweep for the usual Android risk patterns (WebView/JS bridge, sockets/HTTP clients, `Runtime.exec`, reflection/dynamic class loading, external storage, world-readable modes, `PendingIntent`, hardcoded secrets).
5. Scanned the entire git history for committed credentials/keystores.
6. Ran per-package **and per-version** advisory queries against the OSV.dev and NVD APIs, cross-checked against current release metadata, and — for one finding where the advisory's declared coordinates could not settle it — decompiled the shipped artifact to compare method signatures (`javap`) against the upstream fix (§5, SEC-17).
7. Ran a dedicated adversarial pass over the same evidence, deliberately trying to refute each candidate finding; the confirmed issues are in §3 and the refuted ones are recorded explicitly in §6 so they are not re-investigated.
8. Commissioned an **independent adversarial review** (a second reviewer working from the same artifacts, not from these conclusions), then re-verified every claim it added against the repository and the built artifacts before accepting it. Its additions are SEC-14, SEC-15 and SEC-16, plus the refinements to SEC-3 and SEC-5; its refutations are recorded in §6.

### 1.3 Threat model

A launcher is an unusually **low-privilege, low-data** target: it holds no credentials, declares no dangerous permissions, never transmits data, and its only persistent state is a short list of package names and UI preferences. The realistic adversaries are therefore, in order of relevance:

| # | Adversary | Capability |
|---|---|---|
| A1 | **A malicious app installed on the same device** | Can start exported components, register intent filters, request overlays, send implicit intents it can win |
| A2 | **Local/physical or ADB access, or the user's Google account** | Can read backup data, `adb logcat`, `adb backup`/restore |
| A3 | **Compromised build inputs** (upstream fonts, CI actions, dependencies) | Code/files that get bundled into a distributed APK |
| A4 | **A network attacker** | **Not applicable** — no `INTERNET` permission and no network code exist |

Severity in this report is scoped to *this* app and its data. It does not inherit the severity a comparable flaw would have in an app handling credentials, payments or personal data.

### 1.4 Severity scale

| Level | Meaning |
|---|---|
| **Critical** | Remote/zero-interaction compromise, privilege escalation, or credential/PII theft |
| **High** | Data loss/theft or boundary crossing reachable by an ordinary installed app |
| **Medium** | Boundary crossing or data exposure requiring a specific but realistic configuration |
| **Low** | Limited exposure or defense-in-depth gap; exploitability constrained |
| **Informational** | Hygiene, documentation, or hardening observation with no direct exploit |

---

## 2. Executive summary

**Overall risk: LOW.** Minimal Launcher has an unusually small attack surface and, for the most part, it is deliberate rather than accidental. The single most important fact is that the app declares **no permissions of its own** and **no `INTERNET` permission**, so the built APK cannot exfiltrate anything over the network, and a full compromise of the process yields no credentials. There is no network code, no WebView, no JavaScript bridge, no reflection or dynamic code loading, no exported provider or service, no external-storage use, and no world-readable files.

The audit found **no Critical and no High severity issues in the shipped app**. It found one **Medium** issue (cross-profile action mix-up), twelve **Low** issues, and four **Informational** observations. Release hardening is already good: R8 + resource shrinking on, `debuggable`/`testOnly` absent from the release artifact, the Gradle wrapper distribution checksum pinned, receivers registered non-exported, and no secret ever committed.

| ID | Finding | Severity | Adversary |
|---|---|---|---|
| SEC-1 | Cross-profile app launch / app-info / uninstall act on the personal package | **Medium** | user (dual-profile) |
| SEC-2 | `allowBackup="true"` exports launcher preferences to cloud backup & device transfer | Low | A2 |
| SEC-3 | Release-build logcat records handled failures, including installed-app identifiers | Low | A2 |
| SEC-4 | No tapjacking/overlay hardening on the exported home surface | Low | A1 |
| SEC-5 | Debug builds ship exported test components and are `debuggable`/`testOnly` | Low | A1 (only if a debug build is distributed) |
| SEC-6 | Implicit clock/calendar intents can be won by a malicious installed app | Low | A1 |
| SEC-7 | Font fetch script trusts a mutable upstream branch, no integrity verification | Low | A3 |
| SEC-8 | CI actions pinned to mutable tags; no `permissions:` block; no wrapper validation; no SCA/Dependabot | Low | A3 |
| SEC-9 | Dependency freshness and toolchain advisories; lint performs no vulnerability analysis | Low | A3 |
| SEC-10 | Installed-app labels render Unicode bidi controls, enabling name spoofing | Low | A1 |
| SEC-11 | Exported `MainActivity` ignores all incoming intents (currently safe) | Informational | A1 |
| SEC-12 | Unsigned release artifact, no in-repo secret; APK embeds git revision | Informational | — |
| SEC-13 | No `SECURITY.md` / vulnerability disclosure path | Informational | — |
| SEC-14 | `resolveActivity` without `MATCH_DEFAULT_ONLY` allows clock/calendar shadowing DoS | Low | A1 |
| SEC-15 | `app/.gitignore` `release/` silently ignores the `app/src/release/` source set | Low | A3 |
| SEC-16 | OFL license texts are not shipped inside the APK | Informational | — |
| SEC-17 | DataStore 1.1.1 ships a relocated, pre-fix protobuf parser (CVE-2024-7254) | Low (advisory: High) | — (unreachable here) |

**Priority actions**

1. **SEC-1** — pass the `UserHandle` through the gateway and launch/profile-scope actions correctly.
2. **SEC-14** — a one-token fix (`MATCH_DEFAULT_ONLY`) that closes a real shadowing DoS; do it alongside SEC-1.
3. **SEC-17** — bump `datastore` to 1.2.1; no known exploit path exists here, but it is the only shipped artifact carrying vulnerable parser code.
4. **SEC-2 / SEC-3** — decide whether launcher preferences should be backed up at all, and gate `record()` out of release (or drop the identifiers).
5. **SEC-8 / SEC-15 / SEC-7** — pin CI actions to SHAs, add `permissions: contents: read` + wrapper validation + Dependabot, un-hide the release source set, and hash-pin the font download.

---

## 3. Detailed findings

### SEC-1 — Cross-profile app launch, app info and uninstall act on the personal package

**Severity: Medium** · `data/LauncherGateway.kt:42-68`, `data/LaunchableSource.kt:76-89`, `data/AppInfo.kt:31`, `ui/DrawerScreen.kt:157`

The launcher enumerates apps from **every profile in the profile group** via `LauncherApps.getActivityList(null, user)` and records which profile each entry came from:

```kotlin
// data/LaunchableSource.kt:77-88
userManager.userProfiles.flatMap { user ->
    val profileKind = if (user == currentUser) ProfileKind.Current else ProfileKind.Other
    launcherApps.getActivityList(null, user).map { activity ->
        LaunchableEntry(..., profileKind = profileKind, ...)
    }
}
```

`profileKind` then travels into `AppInfo`, but it is used **only to render a label** ("other profile") in the drawer. Every outgoing action is keyed by **package name alone**, and the launch path resolves in the current user:

```kotlin
// data/LauncherGateway.kt:42-56
override fun launch(app: AppInfo): Result<Unit> {
    val existing = context.packageManager.getLaunchIntentForPackage(app.packageName)
    val intent = if (existing != null) {
        Intent(existing).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    } else {
        Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setClassName(app.packageName, app.activityName)   // no UserHandle
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
    return start(intent)
}
```

`openAppInfo()` (`:58-63`) and `uninstall()` (`:65-68`) have the same shape: `Uri.fromParts("package", packageName, null)` with no user handle.

**Impact / exploit scenario.** When the same package is installed both personally and in a work (or secondary) profile — common for chat, browser and productivity apps — the launcher presents two entries but acts on the *personal* one:

- Tapping the **work-profile** entry launches the **personal** instance of the same app. The user believes they are opening their work account while the personal app comes to the foreground (and vice versa) — a work/personal data-boundary confusion caused by the launcher.
- Tapping **"App info"** on the work entry shows the personal app's details.
- Tapping **"Uninstall"** on the work entry raises the uninstall dialog for the **personal** app. A user trying to remove a work app can remove the personal one.
- If the package is installed *only* in another profile, `getLaunchIntentForPackage` returns null and the fallback `setClassName` targets the current user, so the tap simply fails.

No malicious app is required; the defect is reachable by ordinary use. It is Medium rather than High because it requires a dual-profile installation and it crosses a user-visible boundary rather than silently leaking data over a channel the user cannot see.

**Remediation.**

1. Add the `UserHandle` to `AppInfo` / `LauncherAction` and launch through the launcher API:
   `launcherApps.startMainActivity(componentName, user, sourceBounds, opts)`.
2. Scope `openAppInfo` / `uninstall` similarly, or disable them for `ProfileKind.Other` with an explanatory message when no profile-scoped API is available.
3. Note the related, already-tracked item: favorites/hidden are also keyed by package name alone, so the two profiles share one favorite/hidden state (`AppInfo.kt:13-16`, `USER_STORIES.md` PLAT-1). Fixing both together is the coherent change.

---

### SEC-2 — `allowBackup="true"` exports launcher preferences to cloud backup and device transfer

**Severity: Low** · `AndroidManifest.xml:5-7`, `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml`

```xml
<!-- AndroidManifest.xml:4-12 -->
<application
    android:allowBackup="true"
    android:dataExtractionRules="@xml/data_extraction_rules"
    android:fullBackupContent="@xml/backup_rules" ... >
```

```xml
<!-- res/xml/data_extraction_rules.xml -->
<cloud-backup>   <include domain="file" path="datastore/" /> </cloud-backup>
<device-transfer><include domain="file" path="datastore/" /> </device-transfer>
```

The only persisted state is the Preferences DataStore `files/datastore/launcher_settings.preferences_pb`, holding the ordered **favorite package-name list**, the **hidden package-name set**, the theme key, the font key and the 24-hour flag.

**Impact.** This file is uploaded to the user's Google Drive Auto Backup and copied during device-to-device transfer. It discloses which apps the user has chosen to surface and, more sensitively, **which apps the user has deliberately hidden** — a behavioural signal. Anyone with access to the backup set (the Google account, or a restore/transfer flow) can read it. There is no encryption key under the app's control. Note that the installed-app list is visible on the device anyway, so the *marginal* disclosure is the favorites/hidden selection, which is user intent rather than raw device state.

**Secondary observation (correctness, not security).** The `LaunchThemeStore` SharedPreferences mirror (`launcher_launch_theme`, `ui/theme/LaunchTheme.kt:49-65`) is **not** in the include list, so a restored device briefly renders the default launch theme until DataStore is read. Harmless, but the two stores now disagree about what is backed up.

**Remediation.** Decide explicitly and document it:

- A launcher's configuration is trivially recreated, so the lowest-risk choice is `android:allowBackup="false"` (and drop the rules files); or
- Keep backup for user convenience and accept the disclosure, in which case add the launch-theme `sharedpref` domain so the two stores stay consistent.

---

### SEC-3 — Release-build logcat records handled failures, including installed-app identifiers

**Severity: Low** · `data/AppLogger.kt:61-79`, `data/LaunchableMapper.kt:73-75`, `ui/LauncherViewModel.kt:325`

`AppLogger` is well designed: tracing (`debug`/`info`) is gated out of release by `verbose = BuildConfig.DEBUG`. However, `record()` is **not** gated:

```kotlin
// data/AppLogger.kt:73-79
override fun record(tag: String, throwable: Throwable?, message: String?) {
    if (throwable != null) Log.e(TAG_PREFIX + tag, message ?: tag, throwable)
    else                   Log.w(TAG_PREFIX + tag, message ?: tag)
}
```

**What actually reaches release logcat — and what does not.** A full call-site trace is worth stating precisely, because the intuitive reading ("a release logger logs the user's data") is wrong here:

- **The data the app itself treats as sensitive does _not_ reach release logcat.** The search query (`LauncherViewModel.kt:381`), the settings values including `toggle hidden <pkg>` / `toggle favorite <pkg>` (`:483-487` via `:500`), the action subjects and app labels (`:447`), and the broadcast package names (`AppChangeSource.kt:69-71`) are all emitted through `debug()`/`info()`, which `verbose` suppresses. **No search text, no favorites/hidden list, and no theme/font value is written in a release build.**
- **Installed-app identifiers can leak on failure paths.** `LauncherViewModel.kt:449` records the framework exception from `startActivity`; an `ActivityNotFoundException`/`SecurityException` message embeds the Intent — `package:<name>` for uninstall/app-info, `{pkg/activity}` for an explicit launch. Likewise the `app-list-load` failure at `:325` carries the raw enumeration throwable. This fires when an app was uninstalled or disabled between enumeration and the tap.
- **The one interpolated `record` message is effectively dead code today.** `LaunchableMapper.kt:73-75` interpolates the package name, but it only fires if the `AppInfo` data-class constructor throws — and `AppInfo.kt:19-32` is a plain data class whose only computed default (`TextNormalizer.normalize`) cannot throw for any `String`. It is a latent leak, not a live one.

**Impact.** In a release build, an installed app's package/activity name can be written to logcat at `W`/`E` on a failure path. Since Android 4.1 (API 16), an app can only read its own log records unless it holds `READ_LOGS` (`signature|privileged`), so this is **not** remotely or cross-app exploitable. The exposure is limited to `adb logcat`, a captured bug report, a privileged/OEM app, or a rooted device — i.e. adversary A2, who already has broad access. It is a defense-in-depth and privacy-hygiene issue, not a vulnerability.

**Remediation.** Pick one and state it in the `AppLogger` contract:

- in release, log `tag` + `error::class.java.simpleName` only — drop the throwable object and any interpolated identifier; or
- gate `record()` behind the same `verbose` flag and rely on the existing in-UI error surfaces (`ActionFailure`, `SettingsError`, `LoadFailure`), routing real failures to a crash reporter instead.

Either way, remove `$packageName` from `LaunchableMapper.kt:74` / `SourceBackedAppRepository`'s `onSkip` so the latent path cannot become live.

---

### SEC-4 — No tapjacking/overlay hardening on the exported home surface

**Severity: Low** · `AndroidManifest.xml:44-59`, no `filterTouchesWhenObscured` in any layout/composable

`MainActivity` is `exported="true"` and is the HOME activity — by construction it is the base layer of the device's UI and the surface a user interacts with most. No view sets `android:filterTouchesWhenObscured="true"` / `View.setFilterTouchesWhenObscured(true)`, so taps can be delivered to the launcher even while an overlay window is drawing over it.

**Impact.** An app holding `SYSTEM_ALERT_WINDOW` (adversary A1, with a user-granted permission) can draw over the launcher to induce a tap on a chosen icon, or to present a convincing fake home screen. The payoff is bounded: the launcher performs no privileged or data-revealing operation — the worst outcome is that a chosen app is launched, or a favorite is toggled. Modern Android also restricts touch pass-through from overlays and offers `HIDE_OVERLAY_WINDOWS`, which further limits this. This is therefore a hardening gap, not a practical attack.

**Remediation.** If overlay-based UI redressing is in scope, set `filterTouchesWhenObscured` on the window's decor view (`window.decorView.filterTouchesWhenObscured = true` in `onCreate`, alongside `enableEdgeToEdge`), which discards touches while the window is obscured for the whole Compose hierarchy; Compose's `clickable` does not apply this by default. Alternatively, opt in to `HIDE_OVERLAY_WINDOWS`. Otherwise record the acceptance decision.

---

### SEC-5 — Debug builds ship exported test components and are `debuggable`/`testOnly`

**Severity: Low (only if a debug build is distributed)** · `app/build.gradle.kts:119,132`, debug merged manifest `:117-121`

`debugImplementation(libs.androidx.ui.tooling)` and `debugImplementation(libs.androidx.ui.test.manifest)` inject two exported activities into the **debug** manifest:

```xml
<!-- app/build/intermediates/merged_manifest/debug/.../AndroidManifest.xml:117-121 -->
<activity android:name="androidx.activity.ComponentActivity"  android:exported="true" />
<activity android:name="androidx.compose.ui.tooling.PreviewActivity" android:exported="true" />
```

**I verified these are absent from the release manifest and from `app-release-unsigned.apk`.** The release surface is exactly: `MainActivity` + `androidx.profileinstaller.ProfileInstallReceiver` (guarded by `android.permission.DUMP`) + `androidx.startup.InitializationProvider` (`exported="false"`).

**Impact.** A debug artifact is not merely "unminified": the debug manifest sets `android:debuggable="true"` **and** `android:testOnly="true"` (verified in `app/build/intermediates/packaged_manifests/debug/.../AndroidManifest.xml:43,50`; the release manifest has neither). If a debug APK were handed to a user:

- `debuggable="true"` lets anyone with ADB use `run-as`/JDWP to read app-private files — including `files/datastore/launcher_settings.preferences_pb`, i.e. the favorites and hidden lists (SEC-2's data, now with no backup involved);
- the exported `androidx.compose.ui.tooling.PreviewActivity` reads a `composable` extra and reflectively invokes it (`Class.forName` / `newInstance` in `ComposableInvoker`), so any installed app could invoke composables from the app's own classpath — a crash/DoS, not code execution. It is gated on `FLAG_DEBUGGABLE`, which is true only in this variant;
- `testOnly="true"` makes a normal `adb install` fail with `INSTALL_FAILED_TEST_ONLY` and Play refuses the artifact, which is a useful accidental-distribution guard.

This is the standard Compose debug footprint and the variant wiring is correct (`debugImplementation`), so the risk is conditional on distribution rather than a defect.

**Remediation.** Process control: distribute only release artifacts, and add a CI assertion that the release APK has no `android:debuggable`/`testOnly` and no exported component other than the three expected ones (e.g. `apkanalyzer manifest print` or the merged manifest). Optionally override `android:exported="false"` for the two activities in `app/src/debug/AndroidManifest.xml`.

---

### SEC-6 — Implicit clock/calendar intents can be won by a malicious installed app

**Severity: Low** · `data/LauncherGateway.kt:80-109`, `data/SystemScreenTargets.kt:58-67`

The clock and calendar taps use capability-based implicit intents:

```kotlin
// data/SystemScreenTargets.kt:58-67
val CALENDAR = listOf(
    ScreenTarget.Category(ACTION_MAIN, CATEGORY_APP_CALENDAR),
    ScreenTarget.View(ACTION_VIEW, CALENDAR_CONTENT_URI),   // content://com.android.calendar/time
)
val CLOCK = listOf(
    ScreenTarget.Action(ACTION_SHOW_ALARMS),   // android.intent.action.SHOW_ALARMS
    ScreenTarget.Action(ACTION_SET_ALARM),
)
```

**Impact.** A malicious installed app (A1) can register an intent filter for `SHOW_ALARMS`/`SET_ALARM` or `CATEGORY_APP_CALENDAR` and win resolution, so the user's tap opens attacker-controlled UI. **No data is attached** — no extras, no user content, and the `content://` URI is the public, empty platform calendar entry point; `SET_ALARM` carries no alarm/event extras either, so there is no alarm or calendar injection — the outcome is UI redirection/phishing, not data theft or data modification. `ACTION_APPLICATION_DETAILS_SETTINGS`, `ACTION_DELETE` (uninstall) and `ACTION_HOME_SETTINGS` are system-owned and not hijackable by an ordinary app, and the design deliberately avoids hardcoded third-party package names.

**Related defect (see SEC-14).** The same gateway's capability probe is *weaker* than the launch it guards, which turns this from "an attacker can be chosen" into "an attacker can block the feature entirely" — the more concrete problem.

**Remediation.** No change is required for this app's data. For the hijack itself, restrict resolution to system/known-good packages or present a chooser. For uninstall specifically, prefer `PackageManager.getPackageInstaller().uninstall(pkg, intentSender)` with `REQUEST_DELETE_PACKAGES`, which routes through the system installer rather than resolving an implicit `ACTION_DELETE`.

---

### SEC-7 — Font fetch script trusts a mutable upstream branch and does not verify integrity

**Severity: Low** · `tools/fetch-fonts.py:45,86-100`

```python
REPO = "https://raw.githubusercontent.com/google/fonts/main/ofl"   # mutable branch
...
data = fetch(f"{REPO}/{family_dir}/{upstream}")
if data[:4] not in (b"\x00\x01\x00\x00", b"true", b"OTTO"):        # magic bytes only
    raise SystemExit(...)
```

The committed `.ttf` files under `app/src/main/res/font/` are the actual build input and are compiled into every APK. Re-running the script replaces them from whatever `google/fonts@main` currently contains.

**Impact.** If the upstream branch is rewritten or the GitHub account/repo is compromised, a developer re-running the script silently vendors attacker-controlled font files into the app. Font parsers are a memory-corruption surface (Android's is hardened, and this is a build-time, developer-triggered path), and a substituted font could also be a subtle visual-spoofing vector. There is **no** verification that the downloaded bytes match the files currently trusted in the repository.

**Remediation.** Pin the download to an immutable commit SHA instead of `main`, commit a SHA-256 manifest for the 11 expected files, and have the script fail on mismatch. `licenses/` already records provenance; the hash manifest belongs beside it.

---

### SEC-8 — CI/CD hardening gaps

**Severity: Low** · `.github/workflows/ci.yml`

| Observation | Detail |
|---|---|
| Actions pinned to mutable tags | `actions/checkout@v4`, `actions/setup-java@v4`, `gradle/actions/setup-gradle@v4`, `reactivecircus/android-emulator-runner@v2`, `actions/upload-artifact@v4`. A moved/compromised tag executes in CI. |
| No `permissions:` block | The default `GITHUB_TOKEN` scope applies instead of the least-privilege `contents: read`. |
| Trigger breadth | Runs on `pull_request` and on pushes to **all** branches. |
| No dependency/secret scanning | No Dependabot/Renovate config (`.github/dependabot.yml` absent), no secret-scanning or SAST job. |
| Wrapper checksum unenforced | `gradle-wrapper.properties` correctly pins `distributionSha256Sum`, but CI has no `gradle/actions/wrapper-validation` step, so nothing stops a PR from editing `gradlew` / `gradle-wrapper.jar` / the checksum together — the pin is never validated against a known-good value. |
| No release-artifact assertion | Nothing checks that the shipped manifest has no `debuggable`/`testOnly` and only the intended exported components (SEC-5). |

**Impact.** Adversary A3. The blast radius is currently capped by a strong design decision: **the workflow uses no secrets** (release signing is deliberately omitted so `assembleRelease` produces an unsigned artifact), and it triggers on `pull_request` rather than `pull_request_target`, so fork PRs get a read-only token. There is therefore nothing high-value to steal *today*; the risk is that the first secret added to CI inherits a permissive baseline, and that the wrapper-integrity control stays decorative.

**Remediation.**

1. Pin every action to a full commit SHA (keep the version in a trailing comment).
2. Add `permissions: contents: read` at the workflow (or job) level.
3. Add the official `gradle/actions/wrapper-validation` step so the committed wrapper is checked against Gradle's published checksums on every PR.
4. Add a release-artifact assertion (manifest has no `debuggable`/`testOnly`; only `MainActivity`, `ProfileInstallReceiver`, `InitializationProvider`).
5. Add `.github/dependabot.yml` with `gradle` and `github-actions` ecosystems.
6. Add a secret-scanning step/job and, when release signing is introduced, store the keystore in GitHub encrypted secrets, never in the repository.

---

### SEC-9 — Dependency freshness, toolchain advisories and SCA blind spots

**Severity: Low** · `gradle/libs.versions.toml`, `app/build/reports/lint-results-debug.txt`

`lintDebug` reports **0 errors and 55 warnings**, of which **48 are `GradleDependency`** and **6 are `AndroidGradlePluginVersion`** — i.e. *every* lint warning is an "a newer version is available" notice, and **lint performs no vulnerability analysis at all**. The catalog is roughly a year behind current stable releases (full table in §5.3).

Two advisories of substance touch the project, and neither is reachable here:

- **CVE-2026-53914** — unsafe deserialization of Kotlin **build-cache** metadata leading to code execution, affecting the Kotlin Gradle plugin `< 2.4.20-Beta1`. This is a **build-host** issue, not a shipped one, and it becomes remotely reachable only through a shared/remote Gradle build cache (this project uses the local cache). Fixed in Kotlin 2.4.20.
- **AGP 8.7.2's build classpath** drags in `protobuf-java` 3.22.3 (CVE-2024-7254), `commons-io` 2.13.0 (CVE-2024-47554) and `bcpkix-jdk18on` 1.77 (CVE-2025-8916, CVE-2026-5588). Build-time only — never packaged. These are exactly the hits that make vulnerability scanners flag "AGP 8.7.2", and they are **false positives for the shipped APK**.

The real, non-obvious risk is the **SCA blind spot** documented as SEC-17: a vulnerable parser vendored under relocated coordinates inside a shipped AndroidX artifact, which standard dependency scanners cannot match because the vulnerable code lives under `androidx.datastore.preferences.protobuf.*` rather than `com.google.protobuf.*`. "The scanner is green" is therefore not evidence of absence here.

**Remediation.** Introduce a scheduled (not blocking) dependency-update PR flow via Dependabot, and plan a deliberate AGP/Kotlin/Compose upgrade as its own change — which the project already documents as PERF-6. Two of the upgrades (Kotlin → 2.4.20, DataStore → 1.1.2+) also close the advisories above. Treat the toolchain hits as hygiene, not exposure.

---

### SEC-10 — Installed-app labels render Unicode bidi controls, enabling name spoofing

**Severity: Low** · `data/LaunchableSource.kt:82,112`, `data/LaunchableMapper.kt:35`, `ui/DrawerScreen.kt:140`, `data/TextNormalizer.kt:18-23`

The label shown for each app comes straight from the platform (`resolveInfo.loadLabel(pm)` / `activity.label`) and is rendered verbatim by Compose `Text`. `TextNormalizer` normalises case, accents and the Greek final sigma for **matching**, but it does not strip Unicode bidirectional control characters or zero-width characters.

**Impact.** A malicious installed app (A1) can embed a bidi override such as U+202E (RIGHT-TO-LEFT OVERRIDE) or U+2066–U+2069 isolates in its `android:label`, so the drawer renders its name reordered to resemble a legitimate app's (for example, to displace or visually imitate a banking or settings app). The user then taps the wrong entry. This is a UI-spoofing vector only; no code or data of another app is affected, and it is a hazard common to essentially every app drawer.

**Remediation.** Sanitise labels once, in `LaunchableMapper.map` (the single choke point where `AppInfo` is built), removing/replacing Unicode `Cf` (format) characters — at minimum the bidi controls `U+202A–U+202E` and `U+2066–U+2069`, plus zero-width `U+200B–U+200D` and `U+FEFF`. Consider also bounding label length. The search key should be computed from the sanitised label so matching and display stay consistent.

---

### SEC-11 — Exported `MainActivity` accepts arbitrary intents but ignores them

**Severity: Informational** · `AndroidManifest.xml:44-59`, `ui/MainActivity.kt:108-113`

```kotlin
// ui/MainActivity.kt:108-113
override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    logger.debug(TAG_LIFECYCLE, "onNewIntent")
    setIntent(intent)
    vm.onReturnToHome()          // no intent.data / extras are ever read
}
```

Because the activity is `exported="true"` with the HOME **and** `CATEGORY_LAUNCHER` filters, any installed app can start or foreground it, and — due to `launchMode="singleTask"` — re-deliver an arbitrary intent into `onNewIntent`. The activity consumes nothing from the intent — a tree-wide search for `getIntent`/`getStringExtra`/`getData`/`getExtras`/`getParcelableExtra` in `app/src/main` returns nothing — so there is no intent injection, redirect, or deep-link surface today; the only effect is that an app can bring the launcher forward and reset it to the home page. `CATEGORY_LAUNCHER` is broader than a pure home app strictly needs, but it is harmless and is likely intentional (it lets the app be started as a normal app).

Two accepted residual notes, both Informational:

- **Griefing/refresh churn.** A foreground app can repeatedly deliver `MAIN`/`HOME`. Each `onResume` calls `vm.refresh()` (`MainActivity.kt:100`), which requests a full `LauncherApps`/`PackageManager` enumeration. This is not a crash or data-loss path: requests are conflated by a `replay = 1`/`DROP_OLDEST` channel and a 250 ms debounce with `collectLatest` (`LauncherViewModel.kt:243-249,524`), bounding it to roughly four enumerations per second, and `onNewIntent` itself only writes `SavedStateHandle`, not DataStore.
- **Task hijacking on API 26-28.** `minSdk` is 26, and the activity sets no `taskAffinity`/`allowTaskReparenting`, so the pre-Android-10 StrandHogg-class reparenting applies. The impact here is nil — the app has no authentication, no secrets and no privileged screen to overlay, and an attacker who can install an app could simply register as HOME instead. Optional hardening: `android:taskAffinity=""` (verify Recents behaviour afterwards).

**Remediation.** None required. Keep the invariant explicit: if a future feature reads `intent` (e.g. "search for X"), validate `action`/`data`/extras and never trust extras from an exported entry point.

---

### SEC-12 — Signing posture and build provenance

**Severity: Informational** · `app/build.gradle.kts:41-58`, `gradle/wrapper/gradle-wrapper.properties`

- **No secret is committed.** `keystore.properties` is absent and gitignored, and a full `git log --all -p` scan found no key, password, token or keystore in any commit. This is the correct state.
- **The release artifact is unsigned by design**: `apksigner verify` on `app-release-unsigned.apk` returns `DOES NOT VERIFY — Missing META-INF/MANIFEST.MF`. The build intentionally degrades to unsigned when `keystore.properties` is missing so R8 can be exercised in CI. Safe, but it means **no build in this repo is currently verifiable as the official artifact**.
- **The wrapper is pinned**: `distributionSha256Sum=d725d707…` and `validateDistributionUrl=true` are present — a genuine supply-chain control worth calling out as a positive.
- **Minor disclosure**: the APK embeds `META-INF/version-control-info.textproto` containing the exact commit (`revision: "5e48794…"`) and `META-INF/.../app-metadata.properties` with the AGP version. This is useful build provenance, but it does tell an attacker precisely which source revision (and therefore which known issues) an APK was built from.

**Remediation.** When signing is introduced, keep credentials out of the repo (CI secrets / environment), plan for Play App Signing, and decide whether the version-control metadata should ship. Reproducible-build configuration would let a user verify an APK against a revision.

---

### SEC-13 — No vulnerability disclosure policy

**Severity: Informational** · repository root

There is no `SECURITY.md`, and the README has no reporting section, while the project is published at `github.com/bozduran/MinimalLauncher`.

**Remediation.** Add a short `SECURITY.md` with a private reporting channel (GitHub private vulnerability reporting or a dedicated address), a supported-versions statement, and a response expectation.

---

### SEC-14 — `resolveActivity` without `MATCH_DEFAULT_ONLY` allows clock/calendar shadowing DoS

**Severity: Low** · `data/LauncherGateway.kt:92-109`

The fallback order for clock and calendar is decided by a capability probe that does **not** match how the intent will actually be started:

```kotlin
// data/LauncherGateway.kt:100-101
private fun canResolve(target: ScreenTarget): Boolean =
    context.packageManager.resolveActivity(intentFor(target), 0) != null   // flags = 0
```

`startActivity` on an implicit intent only delivers to a component that declares `CATEGORY_DEFAULT`; `resolveActivity(..., 0)` does **not** apply that filter. The probe therefore answers a strictly easier question than the launch.

**Impact.** A malicious installed app (A1) can register an activity for `MAIN`/`CATEGORY_APP_CALENDAR` (or `SHOW_ALARMS`/`SET_ALARM`) **without** `CATEGORY_DEFAULT`. `canResolve()` then returns true for the attacker's component, so `openFirstResolvable` stops there and never tries the real system calendar/clock — and `startActivity` refuses the attacker's own DEFAULT-less component, so the user gets an `ActivityNotFoundException` and a "no calendar app available"-style failure. The attacker never needs to be launched: the two features are denied without any visible attacker UI. This is the more concrete half of SEC-6, and it is a one-token fix.

**Remediation.** Pass `PackageManager.MATCH_DEFAULT_ONLY` to `resolveActivity` so the probe agrees with `startActivity`. Add a unit test asserting that a `DEFAULT`-less candidate is not selected by `ScreenTargetResolver` — the resolver itself is pure and already testable; the flags live in `canResolve`.

---

### SEC-15 — `app/.gitignore` `release/` silently ignores the `app/src/release/` source set

**Severity: Low** · `app/.gitignore:13`

```
# app/.gitignore:8-13
build/
captures/
release/          # ← intended for app/build/outputs/apk/release/
```

A bare `release/` pattern matches at **any depth**, not just the build output. Verified directly:

```
$ git check-ignore -v app/src/release/AndroidManifest.xml
app/.gitignore:13:release/    app/src/release/AndroidManifest.xml
$ git check-ignore -v app/src/release/generated/baselineProfiles/baseline-prof.txt
app/.gitignore:13:release/    app/src/release/generated/baselineProfiles/baseline-prof.txt
```

**Impact.** Two concrete, security-relevant consequences:

1. **A future release-only hardening control would never ship.** Variant-specific manifests are a standard Android hardening tool — a release `AndroidManifest.xml` that narrows the exported surface, asserts `debuggable="false"`, or tightens data-extraction rules, or a release-only logger configuration. As written, such a file is silently ignored: it is never committed, never reviewed, and never built by CI. The failure mode is a security control that the team believes is in place and that is absent from every artifact.
2. **The baseline profile cannot be committed.** `app/src/release/generated/baselineProfiles/` exists on disk (the androidx.baselineprofile plugin writes `baseline-prof.txt` there) and is where the profile must live to be picked up, but the pattern excludes it — so a clean checkout or CI build silently loses it and there is no way to commit the artifact the module exists to produce.

**Remediation.** Replace the bare `release/` with an anchored output pattern (for example `/build/outputs/apk/release/`, which is already covered by the surrounding `build/` rule, so the line can simply be deleted) and, if a release source set is ever needed, add an explicit negation such as `!app/src/release/`. Re-verify with `git check-ignore -v`.

---

### SEC-16 — OFL license texts are not shipped inside the APK

**Severity: Informational (compliance, not a vulnerability)** · `licenses/`, `app/src/main/`

Nine of the bundled typefaces are SIL Open Font License 1.1 works, and their license texts are kept verbatim in `licenses/`. They exist only in the repository: `app/src/main` has no `assets/` or `res/raw/`, and the release APK contains **zero** license entries (`unzip -l app-release-unsigned.apk | grep -ci license` → `0`).

**Impact.** OFL 1.1 requires the copyright notice and license to accompany the font when it is redistributed; bundling the `.ttf` in an APK is redistribution. This is a licensing-compliance gap with no security consequence, but it is a distribution blocker for a public release and is cheap to close now.

**Remediation.** Ship `licenses/` under `res/raw/` (or `assets/`) and surface it from the settings screen as an open-source-licenses view, so the notices travel with the binary.

---

### SEC-17 — DataStore 1.1.1 embeds a pre-fix, relocated protobuf parser (CVE-2024-7254)

**Severity: Low for this deployment** (advisory severity High) · `gradle/libs.versions.toml` (`datastore = "1.1.1"`), shipped in `app-release-unsigned.apk`

`androidx.datastore:datastore-preferences-core` 1.1.1 does not depend on `com.google.protobuf:protobuf-javalite`; it **vendors a repackaged copy** of the protobuf-lite runtime under its own namespace. That copy predates the fix for [CVE-2024-7254 / GHSA-735f-pc8j-v9w8](https://github.com/advisories/ghsa-735f-pc8j-v9w8): parsing nested groups as unknown fields (or against map fields) recurses without bound and crashes with `StackOverflowError`. The advisory is rated **High** — CVSS 4.0 8.7, CVSS 3.1 7.5, `AV:N/AC:L/PR:N/UI:N/…/A:H`.

I verified the shipped artifact directly rather than trusting the advisory's coordinates:

```
$ unzip -l datastore-preferences-core-jvm-1.1.1.jar | grep -c 'androidx/datastore/preferences/protobuf/'
361                                   # relocated protobuf classes inside the shipped jar
$ javap -p -classpath datastore-preferences-core-jvm-1.1.1.jar \
      androidx.datastore.preferences.protobuf.UnknownFieldSchema
  final boolean mergeOneFieldFrom(B, androidx.datastore.preferences.protobuf.Reader)   # 2 args = pre-fix
  # no DEFAULT_RECURSION_LIMIT field is present
```

The upstream fix adds a recursion-depth argument to `mergeOneFieldFrom` plus a `DEFAULT_RECURSION_LIMIT`; the shipped class has the two-argument signature and no such field, i.e. it is the **vulnerable shape**. Because the vulnerable code is relocated, **standard SCA tooling will not match it to CVE-2024-7254** — the advisory names `com.google.protobuf:*`, which is not a dependency of this project at all.

**Why this is rated Low here, not High.** Reachability is what matters, and this app gives the parser nothing but its own file. DataStore Preferences deserializes `files/datastore/launcher_settings.preferences_pb` from app-private storage; there is no network permission, no share/import path, no content provider, and no external storage. To trigger the DoS an attacker must already be able to write the app's private DataStore file — at which point they already have the code-execution-adjacent access that makes the point moot. So it is a genuine, shipped, unpatched-by-scanners code exposure with **no practical exploit path in this app**.

**Remediation.** Bump `datastore` to **1.2.1** (minimum 1.1.2). DataStore 1.1.2 removed the vendored runtime and moved it to the separately-versioned `datastore-preferences-external-protobuf`, which carries the patched three-argument `mergeOneFieldFrom` and the recursion limit. This is also worth recording as a general lesson: for AndroidX artifacts, a green dependency scan does not mean the shipped bytecode is clean.

---

## 4. Verified controls (what the app already gets right)

These were actively tested, not assumed. They are the reason the overall risk is Low.

| Control | Verification |
|---|---|
| **No permissions of its own** | Source manifest declares **zero** `<uses-permission>`. The only permission in the built APK is the androidx-injected, `signature`-level `com.example.minimallauncher.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. `aapt2 dump badging` confirms it. |
| **No network egress possible** | No `INTERNET` permission, and a repository-wide grep found no socket, HTTP client, `URLConnection`, OkHttp/Retrofit or `loadUrl`. Data cannot leave the device over the network even if the process is fully compromised. |
| **No dynamic code / injection surface** | No `WebView`, no `addJavascriptInterface`, no `Runtime.exec`/`ProcessBuilder`, no `DexClassLoader`, no reflection (`Class.forName`). `proguard-rules.pro` correctly notes the app needs no keep rules for these. |
| **Receivers are not exported** | `data/AppChangeSource.kt:90-101` uses `ContextCompat.registerReceiver(..., RECEIVER_NOT_EXPORTED)` for both the package and locale filters. On API 33+ this maps to the platform flag; on API 26-32 `ContextCompat` 1.13.1 instead registers with the injected `…DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, which is `protectionLevel="signature"` and absent from the release manifest for third parties — so the pre-33 path is closed too. Independently, all five actions (`PACKAGE_ADDED/REMOVED/CHANGED/REPLACED`, `LOCALE_CHANGED`) are protected system broadcasts an ordinary app cannot send, so there is no receiver-spoofing or forced-reload DoS. |
| **No data path from incoming intents** | `MainActivity.onNewIntent` calls only `setIntent` + `vm.onReturnToHome()`; no `getIntent`/`getStringExtra`/`getData`/`getExtras`/`getParcelableExtra` call exists anywhere in `app/src/main`. The exported entry point has nothing to inject into. |
| **Private data storage** | DataStore and the launch-theme `SharedPreferences` both use private app storage (`Context.MODE_PRIVATE`). No external storage, no `MODE_WORLD_*`, no `FileProvider`, no content provider. |
| **Release build hardened** | `isMinifyEnabled = true` + `isShrinkResources = true`; neither `debuggable` nor `testOnly` appears in the release merged/packaged manifest (both are present in debug — see SEC-5); `extractNativeLibs="false"`; only the debug variant carries `ui-tooling`/`ui-test-manifest`. |
| **Release component surface is minimal** | Exactly three components: `MainActivity` (exported, by necessity), `ProfileInstallReceiver` (exported but gated by `android.permission.DUMP`, injected by androidx profileinstaller), `InitializationProvider` (`exported="false"`). No exported provider or service, and no `debuggable`/`testOnly`. |
| **Persisted strings cannot steer resource loading** | `paletteFor(key)` and `fontFamilyFor(key)` are static-map lookups with a hardcoded fallback (`Color.kt:246`, `Type.kt:156`); the theme/font keys originate from fixed lists in the settings UI, so a tampered preference cannot select an arbitrary resource or font. Both are total functions — a backup restore injecting an arbitrary key degrades to the default rather than throwing. |
| **Bundled fonts are authentic** | All 15 `.ttf` files carry `name` tables matching their advertised families and SIL-OFL license strings; each of the nine families has a verbatim license in `licenses/`. No proprietary or trial font is bundled. (Packaging the license text is a separate gap — SEC-16.) |
| **No committed secrets** | Full history scan for private keys, `AKIA…`, passwords, API keys and keystores returned nothing. `.gitignore` covers `local.properties`, `keystore.properties`, `*.jks`, `*.keystore`. |
| **Wrapper integrity** | `gradle-wrapper.properties` pins `distributionSha256Sum` and validates the distribution URL. (CI does not yet *enforce* it — SEC-8.) |
| **Static analysis clean, with a caveat** | `lintDebug`: 0 errors, 55 warnings — all dependency-version notices; no security-category issue reported. Lint does **no** vulnerability analysis, so it cannot see SEC-17 (a relocated vulnerable parser inside a shipped AAR); that gap is covered by §5 and by Dependabot if added (SEC-8). |

---

## 5. Dependency analysis

Versions are pinned in `gradle/libs.versions.toml`; the shipped set was cross-checked against the resolved dependency metadata in `app/build/outputs/sdk-dependencies/release/sdkDependencies.txt` (99 resolved artifacts). Method: per-package **and per-version** queries against the OSV.dev and NVD APIs, Google Maven / Maven Central metadata for current releases, and — where an advisory's declared coordinates could not settle the question — direct inspection of the downloaded JAR/AAR.

**Result: two advisories of substance touch this project, both with no practical reachability here; everything else is clean at its pinned version.** The app makes no network calls, parses no untrusted files, exposes no WebView, and loads no dynamic code, so Android library advisories — which almost always require a hostile intent, URL, file or IPC input — have no path in. The material residual risk is **staleness**, not a known exploit.

### 5.1 Shipped code

| Artifact | Pinned | Known advisory at this version | Reachability here | First fixed |
|---|---|---|---|---|
| `androidx.core:core-ktx` | 1.13.1 | none found | — | — |
| `androidx.lifecycle:*` | 2.8.7 | none found | — | — |
| `androidx.activity:activity-compose` | 1.9.3 | none found | — | — |
| Compose BOM | 2024.10.01 | none found (resolves UI/foundation/runtime **1.7.5**, material3 **1.3.1**) | — | — |
| `org.jetbrains.kotlin:kotlin-stdlib` | 2.0.21 | none found | — | — |
| `kotlinx-coroutines-*` | 1.7.3 | none found (the "critical Kotlin coroutines vulnerability" claims circulating online carry **no CVE ID** and were disregarded) | — | — |
| `com.squareup.okio:okio` *(transitive via `datastore-core-okio`)* | **3.4.0** | **CVE-2023-3635** (DoS via malformed gzip in `GzipSource`) affects `>= 2.0.0-RC1, < 3.4.0` — so **not affected**; 3.4.0 is the first patched release | no gzip/untrusted stream is ever read | already fixed |
| `androidx.datastore:datastore-preferences(-core)` | **1.1.1** | **CVE-2024-7254 (see SEC-17)** — a *relocated* protobuf-lite bundled inside the artifact, carrying the pre-fix parser | only parses its own app-private file | **1.1.2** / 1.2.1 |

**CVE-2023-3635 note.** Okio is the one case where a scanner hit lands on a dependency that actually ships — and it is already past the fix. The advisory: [`GHSA-w33c-445m-f8w7`](https://github.com/advisories/ghsa-w33c-445m-f8w7), CVSS 3.1 5.9.

### 5.2 Build-time only (not in the APK)

| Artifact | Pinned | Advisory | Why it does not affect users |
|---|---|---|---|
| Kotlin Gradle plugin | 2.0.21 | **CVE-2026-53914** — unsafe deserialization of build-cache metadata leading to code execution (`< 2.4.20-Beta1`) | Build host only; remote reachability requires a *shared/remote* Gradle build cache. This project uses the local cache. Fix: Kotlin 2.4.20. |
| AGP | 8.7.2 | no CVE in AGP itself, but its build classpath declares `protobuf-java` 3.22.3 (**CVE-2024-7254**), `commons-io` 2.13.0 (**CVE-2024-47554**) and `bcpkix-jdk18on` 1.77 (**CVE-2025-8916**, **CVE-2026-5588**) | Gradle build classpath only — never packaged. Fix: bump AGP, or pin `protobuf-java ≥ 4.28.2`, `commons-io ≥ 2.14.0`, `bcpkix-jdk18on ≥ 1.84`. |
| Baseline-profile plugin | 1.3.4 | none found | build-time |
| JUnit, `androidx.test:*`, uiautomator, benchmark | see catalog | none found (JUnit 4.13.2 is already past CVE-2020-15250, fixed 4.13.1) | test/debug only, absent from release |

> Note for whoever maintains the scanner config: the AGP "vulnerabilities" that scanners report here are exactly the transitive build-classpath hits above, and they are **false positives for the shipped artifact**. Android Security Bulletins do not cover AndroidX at all, so "no advisory" for an AndroidX artifact means no *published* CVE, not proof of correctness.

### 5.3 Maintenance signal

| Artifact | Pinned | Latest stable |
|---|---|---|
| AGP | 8.7.2 | 9.4.0 |
| Kotlin | 2.0.21 | 2.4.20 |
| `androidx.core` | 1.13.1 | 1.19.0 |
| `androidx.lifecycle` | 2.8.7 | 2.11.0 |
| `androidx.activity` | 1.9.3 | 1.13.0 |
| Compose BOM | 2024.10.01 | 2026.09.00 (UI 1.12.1, material3 1.4.0) |
| `androidx.datastore` | 1.1.1 | 1.2.1 |
| `kotlinx-coroutines` | 1.7.3 | 1.11.0 |

Lint flags 48 `GradleDependency` + 6 `AndroidGradlePluginVersion` warnings; the catalog is roughly a year behind. None of this is an exploit, but it is the largest single piece of accrued risk in the project, and two of the upgrades (Kotlin, DataStore) also close advisories. Track them deliberately — the project already sequences a combined upgrade as PERF-6.

> Method note: combines the pinned catalog, the 99 resolved artifacts, the lint result, and per-version advisory research against [OSV.dev](https://api.osv.dev/v1/query) and [NVD](https://nvd.nist.gov/vuln/detail/CVE-2024-7254). Advisories change; wire up Dependabot rather than treating this section as permanently current.

---

## 6. Reviewed and found to be non-issues

Explicitly recorded so they are not re-investigated as open questions:

- **Exported `MainActivity` + `singleTask` + `CATEGORY_LAUNCHER` is not an injection vector**, because `onNewIntent` discards the intent and no code path reads any part of it (SEC-11). Task-hijacking on API 26-28 is possible in principle but has no impact here (no auth/secrets), so it is recorded as Informational in SEC-11 rather than as an open issue.
- **`stateNotNeeded="true"`** does not create a data-exposure path; the only saved state is the last search string, which is cleared on every return to home (`LauncherViewModel.onReturnToHome`), and it is written to the system-held saved-state bundle, not to storage.
- **The `ProfileInstallReceiver` being exported is expected and guarded** by `android.permission.DUMP` (signature/privileged); it is injected by `androidx.profileinstaller` for baseline-profile installation, and third-party apps cannot reach it.
- **The `LaunchThemeStore` SharedPreferences is not backed up**, and this is not a leak: both rule files use exclusive `<include>` lists that name only `files/datastore/`, and the store holds nothing but a theme key. The only consequence is cosmetic — one frame of the default launch window after a restore (noted in SEC-2).
- **Release logcat does not contain the app's sensitive data.** The search query, the favorites/hidden lists, the selected theme/font and the broadcast package names all travel through `debug()`/`info()`, which are suppressed in release. What remains is installed-app identifiers inside framework exception messages (SEC-3).
- **The `content://com.android.calendar/time` intent carries no user data**, so it is not a content-leak path; `SET_ALARM` likewise carries no extras.
- **`paletteFor`/`fontFamilyFor` are total functions over compile-time maps.** A backup restore could inject an arbitrary theme/font key, but both look up a map and fall back to the default; there is no `getIdentifier`/name-based resource lookup and no throwing map access, so a hostile key cannot crash or steer the app.
- **`import androidx.compose.runtime.*` matches in a naive "runtime" grep** are Compose annotations, not `Runtime.exec`; the grep sweep was manually verified. The only reflection anywhere in the project is the debug-only Compose `PreviewActivity` (SEC-5), which is absent from release.
- **No cleartext/network-security-config is needed**: with no `INTERNET` permission and no network code, `usesCleartextTraffic` is irrelevant.
- **Absence of certificate pinning / TLS configuration / WebView flags is not a finding** — there is no network stack and no WebView to configure.
- **No cryptography to review**: no hashing, no `SecureRandom`, no encryption, no authentication, no session handling.
- **Font licenses in `licenses/`** are text/`OFL` files; nothing executable is committed in that tree.

---

## 7. Remediation roadmap

| Priority | Action | Findings | Effort |
|---|---|---|---|
| **P1** | Thread `UserHandle` through `AppInfo`/`LauncherAction` and use `LauncherApps.startMainActivity`; profile-scope app-info/uninstall (or disable them for other profiles) | SEC-1 | Medium |
| **P1** | Pass `PackageManager.MATCH_DEFAULT_ONLY` to `resolveActivity` in `canResolve` (one-token fix; closes the clock/calendar shadowing DoS) | SEC-14 | Small |
| **P2** | Decide and document the backup posture; if keeping backup, add the launch-theme `sharedpref` domain | SEC-2 | Small |
| **P2** | In release log `tag` + exception class only (drop the throwable and identifiers), or gate `record()` on `verbose`; remove `$packageName` from `onSkip` | SEC-3 | Small |
| **P2** | Pin CI actions to SHAs; add `permissions: contents: read`, `gradle/actions/wrapper-validation`, and Dependabot for `gradle` + `github-actions` | SEC-8 | Small |
| **P2** | Bump `androidx.datastore` to 1.2.1 (removes the relocated, pre-fix protobuf parser) | SEC-17 | Small |
| **P3** | Replace `app/.gitignore`'s bare `release/` with an anchored output pattern; negate `app/src/release/` if the source set is needed | SEC-15 | Small |
| **P3** | Pin `tools/fetch-fonts.py` to a commit SHA with a committed SHA-256 manifest | SEC-7 | Small |
| **P3** | Add a CI assertion that the release APK has no `debuggable`/`testOnly` and only the intended exported components; never distribute debug artifacts | SEC-5 | Small |
| **P3** | Set `filterTouchesWhenObscured` on the decor view, or record the accepted risk | SEC-4 | Small |
| **P3** | Strip Unicode bidi/format controls from app labels in `LaunchableMapper` | SEC-10 | Small |
| **P3** | Add `SECURITY.md` with a private reporting channel | SEC-13 | Small |
| **P4** | Restrict clock/calendar resolution to system packages, or use a chooser; prefer `PackageInstaller.uninstall()` for uninstall | SEC-6 | Small |
| **P4** | Ship `licenses/` under `res/raw` or an in-app open-source-licenses screen | SEC-16 | Small |
| **P4** | Plan the AGP/Kotlin/Compose/dependency upgrade as a single deliberate change (also clears CVE-2026-53914 in KGP and the AGP build-classpath advisories) | SEC-9 | Large |
| **P4** | Define the signing/Play App Signing plan and whether build-provenance metadata should ship | SEC-12 | Medium |

---

## 8. Appendix — evidence collected

Commands and artifacts used (read-only):

```
# Source & configuration
grep -rniE "WebView|loadUrl|http://|Socket|URLConnection|exec\(|Runtime\.|Class\.forName|DexClassLoader|externalStorage|PendingIntent|SecureRandom|password|secret|apiKey|token" app baselineprofile tools
cat app/src/main/AndroidManifest.xml res/xml/{backup_rules,data_extraction_rules}.xml app/proguard-rules.pro gradle/libs.versions.toml

# Shipped surface (not just source)
cat app/build/intermediates/merged_manifest/{debug,release}/.../AndroidManifest.xml
cat app/build/intermediates/packaged_manifests/{debug,release}/.../AndroidManifest.xml   # debuggable/testOnly
~/Android/Sdk/build-tools/36.0.0/aapt2 dump badging app/build/outputs/apk/release/app-release-unsigned.apk
~/Android/Sdk/build-tools/36.0.0/apksigner verify --print-certs app/build/outputs/apk/release/app-release-unsigned.apk
unzip -l app/build/outputs/apk/release/app-release-unsigned.apk
unzip -l app/build/outputs/apk/release/app-release-unsigned.apk | grep -ci license

# Variant hygiene / source-set hiding (SEC-15)
git check-ignore -v app/src/release/AndroidManifest.xml app/src/release/generated/baselineProfiles/baseline-prof.txt

# Secrets
git log --all -p | grep -iE "(AKIA[0-9A-Z]{16}|BEGIN [A-Z ]*PRIVATE KEY|password\s*=|api[_-]?key\s*=|secret\s*=)"
git ls-files | grep -iE "keystore|\.jks|secret"

# Static analysis (pre-existing report) and SCA
grep -oE "\[[A-Za-z]+\]$" app/build/reports/lint-results-debug.txt | sort | uniq -c
find ~/.gradle/caches/modules-2/files-2.1/androidx.datastore -name "datastore-preferences-core-jvm-1.1.1.jar"
unzip -l <that jar> | grep -c "androidx/datastore/preferences/protobuf/"      # 361 relocated classes
javap -p -classpath <that jar> androidx.datastore.preferences.protobuf.UnknownFieldSchema
#   -> final boolean mergeOneFieldFrom(B, Reader)   (2-arg = pre-fix; upstream fix adds a depth arg
#      and DEFAULT_RECURSION_LIMIT)  -> SEC-17
# Advisory research: per-version queries to https://api.osv.dev/v1/query and
# https://services.nvd.nist.gov/rest/json/cves/2.0, plus the GitHub Advisory API.
```

Artifacts referenced: `app-release-unsigned.apk` (unsigned, `minSdk 26`/`targetSdk 35`, no `debuggable`/`testOnly`, 0 license entries), `lint-results-debug.{txt,xml,html}` (0 errors / 55 warnings), `sdkDependencies.txt` (99 resolved artifacts), release/debug merged and packaged manifests, `datastore-preferences-core-jvm-1.1.1.jar` from the Gradle cache.

---

*This audit is scoped to the revision and artifacts listed above. It is a point-in-time review, not a guarantee; re-run it after changes to the manifest, the gateway, persistence, or the dependency catalog.*
