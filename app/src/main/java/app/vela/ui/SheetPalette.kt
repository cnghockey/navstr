package app.vela.ui

import androidx.compose.ui.graphics.Color

/**
 * One palette shared by every bottom surface (the place sheet, the
 * directions panel, the route chooser, the steps list and the nav bar), so they
 * read as one consistent sheet instead of several differently-colored cards.
 *
 * Deliberately FIXED (not Material-You tokens) so a wallpaper tint can't wash the
 * text out; choose the variant with the in-app `isAppInDarkTheme()`. Accent color
 * stays the theme `primary` (purple); traffic uses [TrafficGreen]/[TrafficAmber]/
 * [TrafficRed].
 */
object SheetPalette {
    val Amoled = Color(0xFF000000)   // pure black for OLED power saving
    // The cards of the theme (Theme.kt), with its fields as the inset rows.
    val Dark = Color(0xFF1F1F26)     // sheet / card background
    val Light = Color(0xFFFFFFFF)
    val InkDark = Color(0xFFF3F3F6)  // primary text
    val InkLight = Color(0xFF17171C)
    val DimDark = Color(0xFFB0B0BD)  // secondary text
    val DimLight = Color(0xFF5B5B66)
    val RowAmoled = Color(0xFF0D0F11)// inset row / chip background in AMOLED
    val RowDark = Color(0xFF2A2A33)  // inset row / chip background
    val RowLight = Color(0xFFF1F1F7)
    val BorderAmoled = Color(0xFF22252A) // subtle separation line for pure black surfaces

    // Shared traffic-coded colors (route ETAs, the route line, the steps header).
    val TrafficGreen = Color(0xFF1E8E3E)
    val TrafficAmber = Color(0xFFE8923D)
    val TrafficRed = Color(0xFFD93838)

    // Google's open/ETA green *text*: vivid on dark, deep on light. TrafficGreen
    // is the light-theme value; on a dark sheet it reads almost black.
    fun statusGreen(dark: Boolean) = if (dark) Color(0xFF4CAF50) else TrafficGreen

    // The same for what is said in words on a card: a time, a count of cameras. The pastels are for
    // a dark sheet; on white they wash out.
    fun sayGreen(dark: Boolean) = if (dark) Color(0xFF6ED58B) else TrafficGreen
    fun sayAmber(dark: Boolean) = if (dark) TrafficAmber else Color(0xFF9A5200)
    fun sayRed(dark: Boolean) = if (dark) Color(0xFFFF8A80) else Color(0xFFC5221F)

    fun bg(dark: Boolean, amoled: Boolean = false) = when {
        amoled && dark -> Amoled
        dark -> Dark
        else -> Light
    }
    fun ink(dark: Boolean) = if (dark) InkDark else InkLight
    fun dim(dark: Boolean) = if (dark) DimDark else DimLight
    fun row(dark: Boolean, amoled: Boolean = false) = when {
        amoled && dark -> RowAmoled
        dark -> RowDark
        else -> RowLight
    }
}
