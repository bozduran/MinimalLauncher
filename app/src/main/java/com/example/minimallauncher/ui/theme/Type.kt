package com.example.minimallauncher.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.example.minimallauncher.R

/**
 * The launcher's one and only typeface: Tinos.
 *
 * Font switching was removed (see docs/STABILITY.md §4.3), so there is no registry,
 * no stored key and no picker — every text node is drawn in this family. Tinos is the
 * unmodified static build from Google Fonts (`ofl/tinos/Tinos-{Regular,Bold}.ttf`,
 * OFL 1.1 licence in `licenses/Tinos-OFL.txt`), and it sets Greek, so the Greek locale
 * renders in this face rather than falling back to the system font.
 *
 * Upstream publishes only Regular and Bold. The platform matches the `Light` and
 * `Medium` weights the UI asks for to the nearest cut rather than synthesising them,
 * which is why the clock looks slightly heavier than it would with a variable family —
 * the same behaviour the previous multi-font build documented for its static serifs.
 */
val Tinos = FontFamily(
    Font(R.font.tinos_regular, FontWeight.Normal),
    Font(R.font.tinos_bold, FontWeight.Bold),
)

// ── Material scale ───────────────────────────────────────────────────────

/**
 * The Material type scale, drawn in [Tinos].
 *
 * Material reads this on every text node, so it is a constant rather than something
 * rebuilt per composition.
 */
val AppTypography: Typography = run {
    val base = Typography()
    Typography(
        displayLarge = base.displayLarge.copy(fontFamily = Tinos),
        displayMedium = base.displayMedium.copy(fontFamily = Tinos),
        displaySmall = base.displaySmall.copy(fontFamily = Tinos),
        headlineLarge = base.headlineLarge.copy(fontFamily = Tinos),
        headlineMedium = base.headlineMedium.copy(fontFamily = Tinos),
        headlineSmall = base.headlineSmall.copy(fontFamily = Tinos),
        titleLarge = base.titleLarge.copy(fontFamily = Tinos),
        titleMedium = base.titleMedium.copy(fontFamily = Tinos),
        titleSmall = base.titleSmall.copy(fontFamily = Tinos),
        bodyLarge = base.bodyLarge.copy(fontFamily = Tinos),
        bodyMedium = base.bodyMedium.copy(fontFamily = Tinos),
        bodySmall = base.bodySmall.copy(fontFamily = Tinos),
        labelLarge = base.labelLarge.copy(fontFamily = Tinos),
        labelMedium = base.labelMedium.copy(fontFamily = Tinos),
        labelSmall = base.labelSmall.copy(fontFamily = Tinos),
    )
}

// ── the styles the launcher actually uses ────────────────────────────────

/**
 * The text styles the launcher UI actually uses.
 *
 * Screens previously repeated the same `fontFamily`/`fontWeight`/`fontSize`
 * triples inline, so a typographic change meant editing every call site — and
 * `AppTypography` (the Material scale) was bypassed entirely. These keep the
 * exact values the design already had while giving each role one definition.
 *
 * With font switching gone, each entry is a plain value over [Tinos] rather than
 * a composable getter reading a `CompositionLocal`.
 */
object AppTextStyles {

    val Clock = style(FontWeight.Light, 66, lineHeight = 70)

    val Date = style(size = 15)

    val Favorite = style(size = 23)

    /** Onboarding/error hints on the home screen. */
    val Hint = style(size = 13, lineHeight = 20)

    /** The "…and N more" overflow row and other 18sp list rows. */
    val ListRow = style(size = 18)

    /** Drawer rows, and the search field's own text. */
    val DrawerItem = style(size = 20)

    val SearchClear = style(FontWeight.Light, 26)

    val MenuHeader = style(FontWeight.Medium, 15)

    val MenuRow = style(size = 16)

    val ScreenTitle = style(FontWeight.Medium, 22)

    val BackSymbol = style(size = 30)

    val SectionLabel = style(size = 13)

    val ThemeLabel = style(size = 11)
}

/** Builds an [AppTextStyles] entry in [Tinos]. */
private fun style(
    weight: FontWeight = FontWeight.Normal,
    size: Int,
    lineHeight: Int? = null,
): TextStyle = TextStyle(
    fontFamily = Tinos,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight?.sp ?: TextUnit.Unspecified,
)
