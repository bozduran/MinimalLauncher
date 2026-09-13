package com.example.minimallauncher.data

import android.util.Log
import com.example.minimallauncher.BuildConfig

/**
 * The launcher's logging seam.
 *
 * Two kinds of event travel through it, and the split is what keeps the release
 * build quiet:
 *
 *  - **Failures** — [record]. Handled failures are written to logcat in every build,
 *    because the launcher previously discarded them inside bare `runCatching {}`
 *    blocks and "nothing happened" bugs were undiagnosable.
 *  - **Tracing** — [debug] and [info]. These explain what the launcher *did*: which
 *    reload ran, how long the app list took, which package broadcast arrived. They
 *    are verbose, happen on the Home path, and are gated out of release builds by
 *    [LogcatAppLogger].
 *
 * Implementations must be cheap and must never throw — this is called from the
 * main thread while the user is waiting for their home screen. [debug] and [info]
 * are defaulted to no-ops so a logger that only cares about failures (a test fake,
 * a crash reporter) implements one method instead of three.
 *
 * Tests assert against a recording implementation rather than logcat; see
 * `RecordingAppLogger` in `testutil`.
 */
interface AppLogger {

    /**
     * Fine-grained tracing, useful only while actively debugging: per-keystroke
     * search state, individual package broadcasts, receiver registration.
     */
    fun debug(tag: String, message: String) = Unit

    /**
     * A notable but healthy event worth seeing in a debug log without reading
     * every [debug] line: a list loaded, an action dispatched, a setting changed.
     */
    fun info(tag: String, message: String) = Unit

    /**
     * A failure that was handled rather than propagated.
     *
     * @param tag what was being attempted, e.g. `"app-list-load"`.
     * @param throwable the failure, when there is one; a non-null throwable is
     *   logged at error level and everything else at warning level.
     * @param message optional human-readable context.
     */
    fun record(tag: String, throwable: Throwable? = null, message: String? = null)
}

/**
 * [AppLogger] that writes to logcat.
 *
 * @param verbose whether [debug] and [info] are emitted. Defaults to
 *   [BuildConfig.DEBUG], so a release build logs handled failures and nothing
 *   else. R8 does **not** strip `android.util.Log` calls on its own, so this flag
 *   — not the optimiser — is what keeps the release build quiet.
 */
class LogcatAppLogger(
    private val verbose: Boolean = BuildConfig.DEBUG,
) : AppLogger {

    override fun debug(tag: String, message: String) {
        if (verbose) Log.d(TAG_PREFIX + tag, message)
    }

    override fun info(tag: String, message: String) {
        if (verbose) Log.i(TAG_PREFIX + tag, message)
    }

    override fun record(tag: String, throwable: Throwable?, message: String?) {
        if (throwable != null) {
            Log.e(TAG_PREFIX + tag, message ?: tag, throwable)
        } else {
            Log.w(TAG_PREFIX + tag, message ?: tag)
        }
    }

    private companion object {
        const val TAG_PREFIX = "MinimalLauncher/"
    }
}

/** [AppLogger] that discards everything. Useful as a default where logging is irrelevant. */
object NoOpAppLogger : AppLogger {
    override fun record(tag: String, throwable: Throwable?, message: String?) = Unit
}
