package com.example.minimallauncher.ui

/**
 * What Back should do.
 *
 * Extracted from `MainActivity` so the rules are unit-testable and, more
 * importantly, so the one case that would be catastrophic is explicit rather than
 * left to the platform default.
 */
enum class BackAction {

    /** Close the settings surface and return to the previous screen. */
    CloseSettings,

    /** Close the app drawer and return to the home screen. */
    CloseDrawer,

    /**
     * Do nothing — and, more importantly, do not intercept Back at all.
     *
     * On the home screen with nothing open the launcher leaves Back to the platform.
     * Intercepting it was worse than redundant: an always-enabled handler pre-empts
     * the IME's own back handling (the drawer's search field opens the keyboard) and
     * the system's back-to-home animation, so Back could silently stop working. A HOME
     * activity is not finished by the platform's default back handling, which is what
     * the interception was originally there to prevent.
     */
    Stay,
}

/** The launcher's Back rules. */
object BackNavigation {

    fun decide(settingsOpen: Boolean, drawerOpen: Boolean): BackAction = when {
        settingsOpen -> BackAction.CloseSettings
        drawerOpen -> BackAction.CloseDrawer
        else -> BackAction.Stay
    }
}
