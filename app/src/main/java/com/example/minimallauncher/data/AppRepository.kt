package com.example.minimallauncher.data

/**
 * Source of the launchable apps shown by the launcher.
 *
 * Implementations may perform blocking `PackageManager` work, so callers are
 * responsible for dispatching off the main thread. Keeping that decision in the
 * ViewModel (rather than inside the implementation) lets tests inject a
 * `TestDispatcher` and observe the code that actually runs in production.
 */
interface AppRepository {

    /** All launchable apps, excluding this launcher, sorted by label for the active locale. */
    suspend fun loadApps(): List<AppInfo>
}

/**
 * Raised when an enumeration did not answer within the launcher's deadline.
 *
 * A `PackageManager`/`LauncherApps` call is a binder call, and binder calls have no
 * timeout of their own: reading another profile's activities can block until that
 * profile's package manager answers, which on a broken or still-provisioning work
 * profile can be never. A launcher that is still "loading" is a launcher with no way
 * to open anything, so the wait is abandoned at a deadline and the failure is
 * reported to the user instead.
 */
class AppListLoadTimeoutException(timeoutMs: Long) :
    Exception("the app list did not load within $timeoutMs ms")
