package com.example.minimallauncher.data

/**
 * A launchable app entry shown by the launcher.
 *
 * Identity is the **package name**: favorites and hidden settings are stored per
 * package, so anything that treated an app as an activity (the previous
 * `packageName/activityName` key) would show one app several times and make a single
 * favorite action apply to all of its launcher activities.
 *
 * [activityName] is kept only as the launch detail, and [profileKind] records which
 * profile the app came from so the drawer can mark work-profile apps.
 *
 * Note: favorites and hidden settings are still keyed by package name alone, so an
 * app installed both personally and in a work profile shares one favorite/hidden
 * state. Distinguishing them needs a settings-key migration, which is recorded as an
 * open item in USER_STORIES.md (PLAT-1).
 */
data class AppInfo(
    val label: String,
    val packageName: String,
    val activityName: String,
    /**
     * Normalised label used for search matching.
     *
     * Computed once when the entry is built (on the IO dispatcher, while the package
     * list is being read) instead of re-running NFC/NFD normalisation over every
     * installed app on every keystroke.
     */
    val searchKey: String = TextNormalizer.normalize(label),
    val profileKind: ProfileKind = ProfileKind.Current,
) {

    /**
     * A key that is unique across a whole app list, for `LazyColumn` items.
     *
     * [packageName] alone is **not** unique: the same package installed in the
     * personal and in the work profile is two genuinely different apps and is listed
     * twice, by design. Compose treats a repeated item key as a programming error and
     * throws `IllegalArgumentException("Key … was already used")` from the layout
     * pass — and because this app *is* the device's home screen, a crash there leaves
     * the user with no home screen at all. Favorites and hidden state remain keyed by
     * package name; this value exists only to label list items.
     *
     * Deliberately not a constructor property: it must not take part in `equals`, so
     * existing identity semantics are unchanged.
     */
    val listKey: String = "$packageName#${profileKind.name}"
}
