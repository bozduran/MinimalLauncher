package com.example.minimallauncher.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the font registry behind the settings picker.
 *
 * The picker is driven entirely by [AppFonts], so a duplicated or missing key
 * would show up as a broken row in the UI rather than as a crash — exactly the
 * kind of thing that is cheaper to assert here than to notice on a device.
 */
class AppFontsTest {

    /**
     * The eight families the Greek type specimen offers, plus the bundled
     * default.
     *
     * Asserted as a whole set so that dropping or misspelling one fails loudly.
     * The specimen also shows Domine and Old Standard TT, but neither Google
     * Fonts build contains the Greek alphabet (`subsets: latin` in upstream
     * `METADATA.pb`), so they are deliberately absent — see
     * `tools/fetch-fonts.py`, which fails if a shipped family cannot set Greek.
     */
    private val expectedLabels = setOf(
        "JetBrains Mono",
        "Noto Serif",
        "Alegreya",
        "Cardo",
        "Gentium Book Plus",
        "Tinos",
        "Literata",
        "Arimo",
        "Manrope",
    )

    @Test
    fun `every specimen family is offered, and nothing else`() {
        assertEquals(expectedLabels, AppFonts.map { it.label }.toSet())
    }

    @Test
    fun `font keys are unique`() {
        val keys = AppFonts.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `font labels are unique and non-blank`() {
        // A duplicate label would give the picker two indistinguishable rows.
        val labels = AppFonts.map { it.label }
        assertEquals(labels.size, labels.toSet().size)
        assertTrue("labels must not be blank", labels.none { it.isBlank() })
    }

    @Test
    fun `the default key is one of the offered fonts`() {
        // Otherwise a fresh install would render with a family the picker cannot
        // show as selected.
        assertTrue(
            "DEFAULT_FONT_KEY is not in AppFonts",
            AppFonts.any { it.key == DEFAULT_FONT_KEY },
        )
    }

    @Test
    fun `every key resolves back to its own family`() {
        AppFonts.forEach { option ->
            assertSame(option.label, option.family, fontFamilyFor(option.key))
        }
    }

    @Test
    fun `an unknown key falls back to the default family`() {
        // A key stored by a newer build and read by an older one must degrade to a
        // usable launcher, not to a missing font.
        assertSame(JetBrainsMono, fontFamilyFor("no-such-font"))
        assertSame(JetBrainsMono, fontFamilyFor(""))
    }
}
