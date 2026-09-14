package com.example.minimallauncher.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Safe mode is the launcher's last line of defence: the platform marks a HOME process
 * bad — and then refuses to restart it — after a second crash inside two minutes, which
 * leaves the device with no home screen. Entering the degraded mode for exactly that
 * window is what stops the first crash from becoming the second, so the window
 * boundaries are pinned here.
 */
class SafeModeTest {

    private val now = 1_000_000_000L

    @Test
    fun `a hostile exit moments ago requires safe mode`() {
        assertTrue(SafeMode.isRequired(now, listOf(now - 1_000L)))
    }

    @Test
    fun `an exit exactly at the window boundary still requires safe mode`() {
        assertTrue(SafeMode.isRequired(now, listOf(now - SafeMode.WINDOW_MS)))
    }

    @Test
    fun `an exit just outside the window does not`() {
        assertFalse(SafeMode.isRequired(now, listOf(now - SafeMode.WINDOW_MS - 1L)))
    }

    @Test
    fun `no hostile exit does not require safe mode`() {
        assertFalse(SafeMode.isRequired(now, emptyList()))
    }

    @Test
    fun `one recent exit among older ones is enough`() {
        assertTrue(
            SafeMode.isRequired(
                now,
                listOf(now - SafeMode.WINDOW_MS * 10, now - 500L),
            ),
        )
    }

    @Test
    fun `an exit timestamped in the future is ignored`() {
        // A clock that moved backwards must not strand the user in safe mode.
        assertFalse(SafeMode.isRequired(now, listOf(now + 60_000L)))
    }
}
