package com.example.minimallauncher.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.example.minimallauncher.R

/**
 * The bundled monospace face, and the launcher's out-of-the-box UI font.
 */
val JetBrainsMono = FontFamily(
    Font(R.font.jetbrains_mono_light, FontWeight.Light),
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

/**
 * One selectable UI typeface: [key] is what gets persisted, [label] is what the
 * picker shows (set in [family], so the row is its own preview), and [family] is
 * what the whole launcher is then drawn in.
 */
data class FontOption(val key: String, val label: String, val family: FontFamily)

/** The font a fresh install uses, and the fallback for an unknown stored key. */
const val DEFAULT_FONT_KEY = "jetbrains-mono"

// ── families ─────────────────────────────────────────────────────────────
//
// Every family below is the unmodified file from the Google Fonts repository —
// the same build the web specimen loads — and every one of them carries Greek,
// both monotonic and polytonic, so the `values-el` locale renders in the chosen
// face rather than falling back to the system font. Five are published *only*
// as variable fonts; see [variableFamily] for how one file serves every weight.
// Their upstream builds cost ~8 MB on disk, which `tools/fetch-fonts.py`
// re-downloads.
//
// Note that google/fonts/METADATA.pb — not the specimen page — is the source of
// truth for which scripts a family actually has: two families in the "Greek"
// specimen (Domine, Old Standard TT) declare `subsets: latin` only, and a
// browser silently draws their Greek samples in a fallback font.

private val NotoSerif = variableFamily(
    R.font.noto_serif,
    FontWeight.Light, FontWeight.Normal, FontWeight.Medium, FontWeight.Bold,
)

private val Alegreya = variableFamily(
    R.font.alegreya,
    FontWeight.Normal, FontWeight.Medium, FontWeight.Bold,
)

private val Literata = variableFamily(
    R.font.literata,
    FontWeight.Light, FontWeight.Normal, FontWeight.Medium, FontWeight.Bold,
)

private val Arimo = variableFamily(
    R.font.arimo,
    FontWeight.Normal, FontWeight.Medium, FontWeight.Bold,
)

private val Manrope = variableFamily(
    R.font.manrope,
    FontWeight.Light, FontWeight.Normal, FontWeight.Medium, FontWeight.Bold,
)

// Cardo, Gentium Book Plus and Tinos are published as one static file per
// weight, so they are declared directly. They ship Regular and Bold only: the
// platform matches Light and Medium to the nearest cut rather than synthesising
// a weight, which is why a serif in these families looks slightly heavier in
// the clock than the variable families do.
private val Cardo = FontFamily(
    Font(R.font.cardo_regular, FontWeight.Normal),
    Font(R.font.cardo_bold, FontWeight.Bold),
)

private val GentiumBookPlus = FontFamily(
    Font(R.font.gentium_book_plus_regular, FontWeight.Normal),
    Font(R.font.gentium_book_plus_bold, FontWeight.Bold),
)

private val Tinos = FontFamily(
    Font(R.font.tinos_regular, FontWeight.Normal),
    Font(R.font.tinos_bold, FontWeight.Bold),
)

/**
 * Declares [weights] against the single variable file [resId].
 *
 * Without `variationSettings` all four entries would resolve to the same
 * default instance and every other weight would be faux-bolded by the platform,
 * which looks especially wrong on a serif. The `Font(FontVariation.Settings)`
 * overload is still `@ExperimentalTextApi` in Compose 1.7, so the opt-in is
 * confined to this one helper. It is annotated `@RequiresApi(26)`, which the
 * launcher's `minSdk` already satisfies.
 */
@OptIn(ExperimentalTextApi::class)
private fun variableFamily(resId: Int, vararg weights: FontWeight): FontFamily =
    FontFamily(
        weights.map { weight ->
            Font(
                resId = resId,
                weight = weight,
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(weight.weight),
                ),
            )
        },
    )

// ── registry ─────────────────────────────────────────────────────────────

/**
 * Every family the settings screen offers.
 *
 * Adding a `FontOption` here is all it takes for a new font to appear in the
 * picker — the same convention [AppThemes] uses for palettes. Font names are
 * product names, so (like theme names) they are deliberately untranslated.
 *
 * Declared after the families it names: top-level properties initialize in
 * source order, so a list declared above them would see `null`.
 */
val AppFonts: List<FontOption> = listOf(
    FontOption("jetbrains-mono", "JetBrains Mono", JetBrainsMono),
    FontOption("noto-serif", "Noto Serif", NotoSerif),
    FontOption("alegreya", "Alegreya", Alegreya),
    FontOption("cardo", "Cardo", Cardo),
    FontOption("gentium-book-plus", "Gentium Book Plus", GentiumBookPlus),
    FontOption("tinos", "Tinos", Tinos),
    FontOption("literata", "Literata", Literata),
    FontOption("arimo", "Arimo", Arimo),
    FontOption("manrope", "Manrope", Manrope),
)

private val fontsByKey: Map<String, FontFamily> = AppFonts.associate { it.key to it.family }

/**
 * The family for [key], falling back to [JetBrainsMono].
 *
 * The fallback also covers a key written by a newer build and then read by an
 * older one: an unknown value must degrade to a working launcher, never to a
 * missing font.
 */
fun fontFamilyFor(key: String): FontFamily = fontsByKey[key] ?: JetBrainsMono

// ── Material scale ───────────────────────────────────────────────────────

/**
 * The Material type scale, drawn in [fontFamily].
 *
 * A function rather than a constant because the selected family is per-user
 * state: the previous constant pinned every Material component to JetBrains
 * Mono no matter what the settings screen said.
 */
fun appTypography(fontFamily: FontFamily): Typography {
    val base = Typography()
    return Typography(
        displayLarge = base.displayLarge.copy(fontFamily = fontFamily),
        displayMedium = base.displayMedium.copy(fontFamily = fontFamily),
        displaySmall = base.displaySmall.copy(fontFamily = fontFamily),
        headlineLarge = base.headlineLarge.copy(fontFamily = fontFamily),
        headlineMedium = base.headlineMedium.copy(fontFamily = fontFamily),
        headlineSmall = base.headlineSmall.copy(fontFamily = fontFamily),
        titleLarge = base.titleLarge.copy(fontFamily = fontFamily),
        titleMedium = base.titleMedium.copy(fontFamily = fontFamily),
        titleSmall = base.titleSmall.copy(fontFamily = fontFamily),
        bodyLarge = base.bodyLarge.copy(fontFamily = fontFamily),
        bodyMedium = base.bodyMedium.copy(fontFamily = fontFamily),
        bodySmall = base.bodySmall.copy(fontFamily = fontFamily),
        labelLarge = base.labelLarge.copy(fontFamily = fontFamily),
        labelMedium = base.labelMedium.copy(fontFamily = fontFamily),
        labelSmall = base.labelSmall.copy(fontFamily = fontFamily),
    )
}

// ── the styles the launcher actually uses ────────────────────────────────

/**
 * The family every [AppTextStyles] entry is drawn in.
 *
 * Defaulted to JetBrains Mono so a preview or a test that forgets to wrap its
 * content still renders; [MinimalLauncherTheme] provides the user's choice.
 */
val LocalLauncherFontFamily = staticCompositionLocalOf { JetBrainsMono }

/**
 * The text styles the launcher UI actually uses.
 *
 * Screens previously repeated the same `fontFamily`/`fontWeight`/`fontSize`
 * triples inline, so a typographic change meant editing every call site — and
 * `AppTypography` (the Material scale) was bypassed entirely. These keep the
 * exact values the design already had while giving each role one definition.
 *
 * Each entry is a composable getter reading [LocalLauncherFontFamily], so
 * choosing a font in settings restyles every screen without a single call site
 * changing.
 */
object AppTextStyles {

    val Clock: TextStyle
        @Composable @ReadOnlyComposable get() = style(FontWeight.Light, 66, lineHeight = 70)

    val Date: TextStyle
        @Composable @ReadOnlyComposable get() = style(size = 15)

    val Favorite: TextStyle
        @Composable @ReadOnlyComposable get() = style(size = 23)

    /** Onboarding/error hints on the home screen. */
    val Hint: TextStyle
        @Composable @ReadOnlyComposable get() = style(size = 13, lineHeight = 20)

    /** The "…and N more" overflow row and other 18sp list rows. */
    val ListRow: TextStyle
        @Composable @ReadOnlyComposable get() = style(size = 18)

    /** The "↑ apps" footer. */
    val Footer: TextStyle
        @Composable @ReadOnlyComposable get() = style(size = 12)

    /** Drawer rows, and the search field's own text. */
    val DrawerItem: TextStyle
        @Composable @ReadOnlyComposable get() = style(size = 20)

    val SearchClear: TextStyle
        @Composable @ReadOnlyComposable get() = style(FontWeight.Light, 26)

    val MenuHeader: TextStyle
        @Composable @ReadOnlyComposable get() = style(FontWeight.Medium, 15)

    val MenuRow: TextStyle
        @Composable @ReadOnlyComposable get() = style(size = 16)

    val ScreenTitle: TextStyle
        @Composable @ReadOnlyComposable get() = style(FontWeight.Medium, 22)

    val BackSymbol: TextStyle
        @Composable @ReadOnlyComposable get() = style(size = 30)

    val SectionLabel: TextStyle
        @Composable @ReadOnlyComposable get() = style(size = 13)

    val ThemeLabel: TextStyle
        @Composable @ReadOnlyComposable get() = style(size = 11)
}

/** Builds an [AppTextStyles] entry in the currently selected family. */
@Composable
@ReadOnlyComposable
private fun style(
    weight: FontWeight = FontWeight.Normal,
    size: Int,
    lineHeight: Int? = null,
): TextStyle = TextStyle(
    fontFamily = LocalLauncherFontFamily.current,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight?.sp ?: TextUnit.Unspecified,
)
