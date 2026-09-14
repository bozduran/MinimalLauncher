package com.example.minimallauncher.data

import android.app.ApplicationExitInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The launcher's post-mortem reporting only helps if it distinguishes "the user
 * swiped the process away" from "the process was wedged", so the classification is
 * pinned here rather than left to a `when` branch nobody reads.
 */
class ProcessExitReasonsTest {

    @Test
    fun `an anr is named and treated as hostile`() {
        assertEquals("ANR", ProcessExitReasons.name(ApplicationExitInfo.REASON_ANR))
        assertTrue(ProcessExitReasons.isHostile(ApplicationExitInfo.REASON_ANR))
    }

    @Test
    fun `crashes and memory pressure are hostile`() {
        assertTrue(ProcessExitReasons.isHostile(ApplicationExitInfo.REASON_CRASH))
        assertTrue(ProcessExitReasons.isHostile(ApplicationExitInfo.REASON_CRASH_NATIVE))
        assertTrue(ProcessExitReasons.isHostile(ApplicationExitInfo.REASON_LOW_MEMORY))
        assertTrue(ProcessExitReasons.isHostile(ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE))
    }

    @Test
    fun `ordinary exits are not hostile`() {
        assertFalse(ProcessExitReasons.isHostile(ApplicationExitInfo.REASON_EXIT_SELF))
        assertFalse(ProcessExitReasons.isHostile(ApplicationExitInfo.REASON_USER_REQUESTED))
        assertFalse(ProcessExitReasons.isHostile(ApplicationExitInfo.REASON_USER_STOPPED))
        assertFalse(ProcessExitReasons.isHostile(ApplicationExitInfo.REASON_SIGNALED))
        assertFalse(ProcessExitReasons.isHostile(ApplicationExitInfo.REASON_OTHER))
    }

    @Test
    fun `an unknown reason is reported with its code rather than dropped`() {
        assertEquals("unknown(4242)", ProcessExitReasons.name(4242))
        assertFalse(ProcessExitReasons.isHostile(4242))
    }
}
