package com.example.minimallauncher.data

import java.text.Collator
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The app list can legitimately contain the same package twice — once per profile —
 * so the value used as a `LazyColumn` key must not be the package name.
 *
 * A repeated key throws `IllegalArgumentException("Key … was already used")` from
 * Compose's *measure* pass, which no composable can catch, and this app is the
 * device's home screen. These tests pin the property that makes that impossible.
 */
class AppInfoListKeyTest {

    @Test
    fun `the same package in two profiles has two distinct list keys`() {
        val personal = AppInfo("Chrome", "com.android.chrome", "com.android.chrome.Main")
        val work = AppInfo(
            label = "Chrome",
            packageName = "com.android.chrome",
            activityName = "com.android.chrome.Main",
            profileKind = ProfileKind.Other,
        )

        assertEquals("the package name is shared by design", personal.packageName, work.packageName)
        assertNotEquals(
            "identical keys in a LazyColumn crash the launcher",
            personal.listKey,
            work.listKey,
        )
    }

    @Test
    fun `one package in one profile has one list key regardless of activity`() {
        val primary = AppInfo("Chrome", "com.android.chrome", "com.android.chrome.Main")
        val alias = AppInfo("Chrome", "com.android.chrome", "com.android.chrome.Alias")

        assertEquals(primary.listKey, alias.listKey)
    }

    @Test
    fun `a mapped list that repeats a package still has unique keys`() {
        val entries = listOf(
            LaunchableEntry("Chrome", "com.android.chrome", "com.android.chrome.Main"),
            LaunchableEntry(
                label = "Chrome",
                packageName = "com.android.chrome",
                activityName = "com.android.chrome.Main",
                profileKind = ProfileKind.Other,
            ),
            LaunchableEntry("Maps", "com.google.android.apps.maps", "com.google.android.apps.maps.Main"),
        )

        val apps = LaunchableMapper.map(
            entries = entries,
            collator = Collator.getInstance(Locale.ENGLISH),
            selfPackage = "com.example.minimallauncher",
        )

        assertEquals(3, apps.size)
        assertEquals(
            "the duplicate-package case this key exists for must be reachable",
            2,
            apps.count { it.packageName == "com.android.chrome" },
        )
        assertEquals(
            "every LazyColumn key must be unique",
            apps.size,
            apps.map { it.listKey }.toSet().size,
        )
    }
}
