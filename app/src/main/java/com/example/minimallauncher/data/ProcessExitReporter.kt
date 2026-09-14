package com.example.minimallauncher.data

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi

/**
 * Names for the platform's process-exit reasons.
 *
 * Pure and separate from the Android-facing reporter so every reason the launcher
 * cares about can be asserted in a JVM test; referencing the `ApplicationExitInfo`
 * constants is safe here because they are compile-time `int`s.
 */
object ProcessExitReasons {

    /** A human-readable name for an [ApplicationExitInfo] reason code. */
    fun name(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_EXIT_SELF -> "exit-self"
        ApplicationExitInfo.REASON_SIGNALED -> "signaled"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "low-memory"
        ApplicationExitInfo.REASON_CRASH -> "crash"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "native-crash"
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "initialization-failure"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "permission-change"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "excessive-resource-usage"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "user-requested"
        ApplicationExitInfo.REASON_USER_STOPPED -> "user-stopped"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "dependency-died"
        ApplicationExitInfo.REASON_OTHER -> "other"
        ApplicationExitInfo.REASON_FREEZER -> "freezer"
        ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> "package-state-change"
        ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "package-updated"
        else -> "unknown($reason)"
    }

    /**
     * True when the exit was the launcher being killed *while misbehaving* — wedged,
     * crashed or starved — as opposed to being stopped normally by the user or the
     * system.
     *
     * These are the reasons that trigger [SafeMode]: a second such exit within two
     * minutes makes the platform mark the process bad, and a bad HOME process is not
     * restarted from a background start.
     */
    fun isHostile(reason: Int): Boolean = when (reason) {
        ApplicationExitInfo.REASON_ANR,
        ApplicationExitInfo.REASON_CRASH,
        ApplicationExitInfo.REASON_CRASH_NATIVE,
        ApplicationExitInfo.REASON_LOW_MEMORY,
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
        -> true

        else -> false
    }
}

/**
 * When the next launch must be degraded.
 *
 * The platform marks a process bad after a second crash inside its own
 * `MIN_CRASH_INTERVAL` of two minutes, and then refuses to start it from a background
 * start. For the HOME app that means the device is left with no home screen and no
 * automatic switch to another launcher. Starting degraded for that same window is what
 * keeps a single crash from becoming a second one.
 */
object SafeMode {

    /** How recent a hostile exit must be for the next launch to start degraded. */
    const val WINDOW_MS = 2 * 60 * 1000L

    /**
     * True when any of [hostileExitMillis] falls inside [WINDOW_MS] before [nowMillis].
     *
     * Pure, so the boundaries are tested rather than eyeballed: an exit exactly at the
     * edge counts, an older one does not, and a timestamp in the future (a clock that
     * moved backwards) must not degrade anything.
     */
    fun isRequired(nowMillis: Long, hostileExitMillis: List<Long>): Boolean =
        hostileExitMillis.any { exit -> exit <= nowMillis && nowMillis - exit <= WINDOW_MS }
}

/**
 * Reports how the *previous* launcher process died, and decides whether this launch
 * has to be degraded.
 *
 * The user's report is "sometimes the app gets stuck and I can't do anything with the
 * phone" — intermittent, and gone by the time anyone looks. The platform keeps the
 * answer: `ApplicationExitInfo` records why the last process ended and, for an ANR,
 * keeps the trace the system captured. Reading it turns "it froze sometimes" into a
 * stack trace naming the blocked main thread, and [SafeMode] turns a repeat offender
 * into a launch that cannot crash the same way twice.
 */
interface ProcessExitReporter {

    /**
     * Whether this launch must be degraded because the process died hostilely very
     * recently.
     *
     * This is the one platform query deliberately made on the main thread: the answer
     * decides what may be composed at all, so it has to be known before the first
     * frame. It is a single local binder call over a short list, unlike the app
     * enumeration, which is unbounded and therefore kept off the main thread. Never
     * throws.
     */
    fun isSafeModeRequired(nowMillis: Long): Boolean

    /**
     * Logs the exits the last [isSafeModeRequired] read returned, including any trace
     * the system captured. Call this off the main thread.
     */
    fun reportRecentExits()
}

/**
 * [ProcessExitReporter] backed by `ActivityManager.getHistoricalProcessExitReasons`.
 *
 * Requires API 30; on older releases there is no public API for this and both methods
 * are no-ops, which is why callers depend on the [ProcessExitReporter] interface.
 */
class AndroidProcessExitReporter(
    context: Context,
    private val logger: AppLogger = NoOpAppLogger,
) : ProcessExitReporter {

    private val appContext = context.applicationContext

    /**
     * What the last read returned, so the trace is not fetched twice.
     *
     * Written on the main thread by [isSafeModeRequired] and read on a background
     * thread by [reportRecentExits]; volatile for the explicit happens-before.
     */
    @Volatile
    private var lastRead: List<ApplicationExitInfo> = emptyList()

    override fun isSafeModeRequired(nowMillis: Long): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return SafeMode.isRequired(nowMillis, hostileExitTimestamps(readExits()))
    }

    override fun reportRecentExits() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        logExits(lastRead)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun readExits(): List<ApplicationExitInfo> {
        val activityManager = appContext.getSystemService(ActivityManager::class.java)
            ?: return emptyList()
        return try {
            activityManager.getHistoricalProcessExitReasons(appContext.packageName, 0, MAX_EXITS)
                .also { lastRead = it }
        } catch (error: Exception) {
            // Diagnostics must never be the reason the launcher fails to start.
            logger.record(TAG, error, "could not read previous process exits")
            emptyList()
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun hostileExitTimestamps(exits: List<ApplicationExitInfo>): List<Long> =
        exits.filter { ProcessExitReasons.isHostile(it.reason) }.map { it.timestamp }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun logExits(exits: List<ApplicationExitInfo>) {
        exits.forEach { exit ->
            val summary =
                "previous exit: ${ProcessExitReasons.name(exit.reason)} " +
                    "at ${exit.timestamp} importance=${exit.importance} " +
                    "description=${exit.description.orEmpty()}"
            if (ProcessExitReasons.isHostile(exit.reason)) {
                // Recorded, not traced: this is the evidence for a freeze that has
                // already happened and must survive into a release build's logcat.
                logger.record(TAG, null, summary)
                logTrace(exit)
            } else {
                logger.debug(TAG, summary)
            }
        }
    }

    /**
     * Logs the beginning of the trace the system took before the process died.
     *
     * Truncated deliberately: an ANR trace is tens of kilobytes and logcat drops long
     * messages, but the head of it contains the main thread's stack — the part that
     * names what was blocked.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun logTrace(exit: ApplicationExitInfo) {
        val trace = try {
            exit.traceInputStream?.bufferedReader()?.use { it.readText() }
        } catch (error: Exception) {
            logger.record(TAG, error, "could not read the previous exit's trace")
            null
        } ?: return

        logger.record(
            TAG,
            null,
            "previous exit trace (first $TRACE_CHARS chars):\n${trace.take(TRACE_CHARS)}",
        )
    }

    private companion object {
        const val TAG = "process-exit"

        /** How many recent exits to consider; the launcher only cares about the last few. */
        const val MAX_EXITS = 5

        /** Enough of an ANR trace to reach the main thread's stack. */
        const val TRACE_CHARS = 2_500
    }
}
