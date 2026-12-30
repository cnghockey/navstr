package app.vela.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext

// One set of colors for the whole app: near-white pages with white cards by day, near-black pages with
// cards a step above them at night, and the logo's purple for what can be tapped. The containers are
// tints of that purple, so the map's buttons and the selected chips match. Orange is for sats only
// ([NavStrOrange]).
private val LightColors = lightColorScheme(
    background = androidx.compose.ui.graphics.Color(0xFFF6F6FA),
    surface = androidx.compose.ui.graphics.Color(0xFFF6F6FA),
    surfaceContainerLowest = androidx.compose.ui.graphics.Color(0xFFFFFFFF), // the cards
    surfaceContainerLow = androidx.compose.ui.graphics.Color(0xFFF1F1F7),
    surfaceContainer = androidx.compose.ui.graphics.Color(0xFFECECF2), // fields
    surfaceContainerHigh = androidx.compose.ui.graphics.Color(0xFFE5E5ED),
    surfaceContainerHighest = androidx.compose.ui.graphics.Color(0xFFE2E2EA),
    onSurface = androidx.compose.ui.graphics.Color(0xFF17171C),
    onBackground = androidx.compose.ui.graphics.Color(0xFF17171C),
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFFECECF2),
    onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFF5B5B66),
    outline = androidx.compose.ui.graphics.Color(0xFF767683),
    outlineVariant = androidx.compose.ui.graphics.Color(0xFFD3D3DE),
    primary = NavStrPurple,
    onPrimary = androidx.compose.ui.graphics.Color.White,
    primaryContainer = androidx.compose.ui.graphics.Color(0xFFEBDFFB),
    onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFF3B0F73),
    secondary = NavStrPurpleDark,
    secondaryContainer = androidx.compose.ui.graphics.Color(0xFFEBDFFB),
    onSecondaryContainer = androidx.compose.ui.graphics.Color(0xFF3B0F73),
    error = androidx.compose.ui.graphics.Color(0xFFB3261E),
    errorContainer = androidx.compose.ui.graphics.Color(0xFFFCE4E2),
    tertiary = VelaAmber,
    // Attention surfaces (the faster-route offer, warn-level notices) ride tertiaryContainer.
    // Without these, Material's baseline kicked in and drew them PINK (user 2026-07-14) -
    // amber tints match the VelaAmber accent.
    tertiaryContainer = androidx.compose.ui.graphics.Color(0xFFFFDCBE),
    onTertiaryContainer = androidx.compose.ui.graphics.Color(0xFF2C1600),
)

private val DarkColors = darkColorScheme(
    background = androidx.compose.ui.graphics.Color(0xFF121216),
    surface = androidx.compose.ui.graphics.Color(0xFF121216),
    surfaceContainerLowest = androidx.compose.ui.graphics.Color(0xFF0E0E12),
    surfaceContainerLow = androidx.compose.ui.graphics.Color(0xFF17171C),
    surfaceContainer = androidx.compose.ui.graphics.Color(0xFF1F1F26), // the cards
    surfaceContainerHigh = androidx.compose.ui.graphics.Color(0xFF2A2A33), // fields
    surfaceContainerHighest = androidx.compose.ui.graphics.Color(0xFF34343F),
    onSurface = androidx.compose.ui.graphics.Color(0xFFF3F3F6),
    onBackground = androidx.compose.ui.graphics.Color(0xFFF3F3F6),
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFF34343F),
    onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFB0B0BD),
    outline = androidx.compose.ui.graphics.Color(0xFF757584),
    outlineVariant = androidx.compose.ui.graphics.Color(0xFF4A4A57),
    primary = NavStrPurpleLight,
    onPrimary = androidx.compose.ui.graphics.Color(0xFF2A0A55),
    primaryContainer = androidx.compose.ui.graphics.Color(0xFF36264F),
    onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFFE6D8FF),
    secondary = NavStrPurple,
    secondaryContainer = androidx.compose.ui.graphics.Color(0xFF36264F),
    onSecondaryContainer = androidx.compose.ui.graphics.Color(0xFFE6D8FF),
    error = androidx.compose.ui.graphics.Color(0xFFFFB4AB),
    errorContainer = androidx.compose.ui.graphics.Color(0xFF4A1D1A),
    tertiary = VelaAmber,
    // See LightColors: baseline tertiaryContainer is pink; keep the attention cards amber.
    tertiaryContainer = androidx.compose.ui.graphics.Color(0xFF6B4520),
    onTertiaryContainer = androidx.compose.ui.graphics.Color(0xFFFFDCBE),
)

/** The ground of a card of settings: white by day, a step above the page at night. */
val androidx.compose.material3.ColorScheme.card: androidx.compose.ui.graphics.Color
    get() = if (surface.luminance() > 0.5f) surfaceContainerLowest else surfaceContainer

// AMOLED: the dark scheme on TRUE BLACK surfaces (every lit pixel costs battery on OLED, and
// pure black is its own look). Container roles step up in near-blacks so cards and the title bar
// still read as layers; the thin borders on Settings cards carry the structure.
private val AmoledColors = DarkColors.onTrueBlack()

/** A dark scheme on true black surfaces, its accents kept: Vela's own, or the wallpaper's. */
private fun androidx.compose.material3.ColorScheme.onTrueBlack() = copy(
    background = androidx.compose.ui.graphics.Color(0xFF000000),
    surface = androidx.compose.ui.graphics.Color(0xFF000000),
    surfaceDim = androidx.compose.ui.graphics.Color(0xFF000000),
    surfaceContainerLowest = androidx.compose.ui.graphics.Color(0xFF000000),
    surfaceContainerLow = androidx.compose.ui.graphics.Color(0xFF08080B),
    surfaceContainer = androidx.compose.ui.graphics.Color(0xFF111116),
    surfaceContainerHigh = androidx.compose.ui.graphics.Color(0xFF191920),
    surfaceContainerHighest = androidx.compose.ui.graphics.Color(0xFF22222B),
)

/**
 * App theme. Vela's explicit Google-style light/dark schemes by default; Material You dynamic
 * color (issue #15) when the user opts in via Settings -> Appearance ([DynamicColor]).
 *
 * The dynamic scheme is sanity-checked before use: on some ROMs (observed on GrapheneOS)
 * `dynamicDarkColorScheme` handed back a *light* background, which broke "Dark" for every
 * MaterialTheme surface (Settings etc.). If the scheme's background luminance contradicts
 * the requested theme, Vela falls back to its own colors - the Light/Dark switch is the
 * contract and always wins. Accent legibility comes from using the scheme's PAIRED slots
 * everywhere (primary with onPrimary, container with onContainer), which the system
 * generates at accessible contrast in both themes.
 */
@Composable
fun VelaTheme(
    darkTheme: Boolean = isAppInDarkTheme(),
    dynamicColor: Boolean = DynamicColor.on.value,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val dyn = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            val saneBackground = if (darkTheme) dyn.background.luminance() < 0.4f else dyn.background.luminance() > 0.6f
            val scheme = if (saneBackground) dyn else if (darkTheme) DarkColors else LightColors
            // AMOLED with the wallpaper's colors: its accents on the same true black surfaces.
            // The wallpaper's own dark surfaces are a tinted gray, which made the two settings
            // together look like plain Dark on every menu screen (issue 709).
            if (darkTheme && isAppInAmoled()) scheme.onTrueBlack() else scheme
        }
        // AMOLED is a flavor of DARK, so it must yield when something resolves the app to light -
        // the day/night-while-navigating override (issue #262) does exactly that, and without the
        // darkTheme guard a daylight drive got a black UI over a light map.
        isAppInAmoled() && darkTheme -> AmoledColors
        darkTheme -> DarkColors
        else -> LightColors
    }
    val family = app.vela.ui.AppFont.family.value
    val typography = androidx.compose.runtime.remember(family) { velaTypography(family) }
    MaterialTheme(colorScheme = colorScheme, typography = typography, content = content)
}

/** True only while the wallpaper's colors are really in use: the setting is on AND the phone's
 *  scheme passed the check above. Where it fell back to Vela's own scheme, a "wallpaper colored"
 *  button would come out purple. */
@Composable
fun wallpaperColorsInUse(): Boolean =
    DynamicColor.on.value && MaterialTheme.colorScheme.primary.let { it != NavStrPurple && it != NavStrPurpleLight }
