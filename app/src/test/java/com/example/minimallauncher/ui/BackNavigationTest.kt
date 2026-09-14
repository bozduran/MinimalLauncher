package com.example.minimallauncher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Unit tests for [BackNavigation] (USER_STORIES.md PLAT-2).
 *
 * The important case is the last one: this app is the device's HOME activity, so
 * "Back on the home screen" must resolve to [BackAction.Stay]. The launcher does not
 * intercept Back in that state, and the platform neither finishes a HOME activity nor
 * leaves the user without a home screen.
 */
class BackNavigationTest {

    @Test
    fun `back closes settings before the drawer`() {
        assertEquals(BackAction.CloseSettings, BackNavigation.decide(settingsOpen = true, drawerOpen = true))
        assertEquals(BackAction.CloseSettings, BackNavigation.decide(settingsOpen = true, drawerOpen = false))
    }

    @Test
    fun `back on the drawer returns to the home screen`() {
        assertEquals(BackAction.CloseDrawer, BackNavigation.decide(settingsOpen = false, drawerOpen = true))
    }

    @Test
    fun `back on the home screen does nothing`() {
        assertEquals(BackAction.Stay, BackNavigation.decide(settingsOpen = false, drawerOpen = false))
    }

    @Test
    fun `there is no action that finishes the launcher`() {
        // Guards the HOME-activity rule: every reachable combination must resolve to
        // one of the three handled actions, and none of them finishes the Activity.
        val allActions = listOf(true, false).flatMap { settings ->
            listOf(true, false).map { drawer -> BackNavigation.decide(settings, drawer) }
        }

        assertEquals(
            setOf(BackAction.CloseSettings, BackAction.CloseDrawer, BackAction.Stay),
            allActions.toSet(),
        )
    }
}
