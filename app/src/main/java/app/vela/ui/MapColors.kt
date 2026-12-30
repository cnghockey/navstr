package app.vela.ui

import android.content.Context
import androidx.compose.runtime.mutableStateOf

/**
 * Process-wide map color-set pick (same reactive-holder shape as AppTheme/UiScale).
 * Three sets ship compiled: "modern" (the palette pixel-sampled from the Google app,
 * the default), "classic" (the pre-sample look the project archived in
 * SPEC section 6.2 - white roads, soft-yellow motorways, true greens) and "contrast"
 * (a night palette with warm streets on slate land; by day it draws as modern). The user's
 * pick persists in `map_palette`; with NO pick, the signed calibration bundle's
 * `defaultMapPalette` decides (pushed by MapViewModel at init), so the fleet default
 * can change remotely without an app release - a user's own pick always wins.
 */
object MapColors {
    /** NavSTR's own, and the default: gray-lavender land, white roads, so that the purple route and
     *  the pins are what stands out. */
    const val CALM = "calm"
    const val MODERN = "modern"
    const val CLASSIC = "classic"
    const val CONTRAST = "contrast"

    /** The user's explicit pick, or "" when they never chose. */
    val picked = mutableStateOf("")

    /** The calibration bundle's fleet default (pushed by the VM once the store loads). */
    val remoteDefault = mutableStateOf(MODERN)

    fun init(context: Context) {
        picked.value = context.getSharedPreferences("vela_settings", Context.MODE_PRIVATE)
            .getString("map_palette", "") ?: ""
    }

    fun set(context: Context, palette: String) {
        picked.value = palette
        context.getSharedPreferences("vela_settings", Context.MODE_PRIVATE)
            .edit().putString("map_palette", palette).apply()
    }

    /** The palette to draw with right now. "modern" in the bundle is Vela's default, not a wish to
     *  change NavSTR's, so with no pick it means [CALM]. */
    fun current(): String = picked.value.ifBlank { remoteDefault.value.takeIf { it != MODERN } ?: CALM }

    fun calm(): Boolean = current() == CALM

    fun classic(): Boolean = current() == CLASSIC
    fun contrast(): Boolean = current() == CONTRAST
}
