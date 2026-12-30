package app.vela.ui

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import app.vela.R
import java.io.File

/**
 * The typeface of the app's own screens (issue #252).
 *
 * **Figtree** is the default: three weights, open-licensed (SIL OFL, `assets/licenses`). Google Sans
 * Flex and Vazirmatn (Persian and Arabic) come with the app too, under the same license. Figtree has
 * no Vietnamese letters, so a phone in Vietnamese starts on Google Sans Flex, or a word would mix two
 * fonts. For a script the chosen font lacks (Cyrillic, Greek, Hebrew, CJK), Android draws whole words
 * in its system font.
 *
 * The user can also hand over a font file of their own. Android has no API to list the fonts that are
 * installed, and its download-a-font service is part of Play Services. The file is copied into app
 * storage and read there. NavSTR never sends it anywhere: whatever someone is licensed to have on
 * their phone, they can use here.
 *
 * **This changes the app's screens only, NOT map labels.** Those are drawn by MapLibre from
 * pre-generated signed-distance-field glyph atlases (see MapFonts - the Roboto-over-Noto set on
 * Pages), not from a system typeface: turning an arbitrary TTF into those atlases means rendering
 * every glyph range on-device, which is a different project entirely. So a custom font restyles the
 * sheets, search, settings and nav cards; the street names on the map stay as they are.
 */
object AppFont {
    enum class Choice { FIGTREE, FLEX, VAZIRMATN, SYSTEM, CUSTOM }

    val choice = mutableStateOf(Choice.FIGTREE)

    /** The family to draw UI text in, or null for the platform default. Read in the theme. */
    val family = mutableStateOf<FontFamily?>(null)

    /** File name of the user's own font, for display. */
    val customName = mutableStateOf<String?>(null)

    private fun figtree(): FontFamily = FontFamily(
        Font(R.font.figtree_regular, FontWeight.Normal),
        Font(R.font.figtree_semibold, FontWeight.Medium), // Material's titles and buttons ask for Medium
        Font(R.font.figtree_semibold, FontWeight.SemiBold),
        Font(R.font.figtree_bold, FontWeight.Bold),
    )

    /** One Font per weight the type scale uses, each pinning the variable font's weight axis. */
    @OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
    private fun flex(): FontFamily = FontFamily(
        listOf(400, 500, 600, 700).map { w ->
            Font(R.font.google_sans_flex, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
        },
    )

    private fun vazirmatn(): FontFamily = FontFamily(
        Font(R.font.vazirmatn_regular, FontWeight.Normal),
        Font(R.font.vazirmatn_medium, FontWeight.Medium),
        Font(R.font.vazirmatn_semibold, FontWeight.SemiBold),
        Font(R.font.vazirmatn_bold, FontWeight.Bold),
    )

    private fun show(c: Choice) {
        choice.value = c
        customName.value = null
        family.value = when (c) {
            Choice.FIGTREE -> figtree()
            Choice.FLEX -> flex()
            Choice.VAZIRMATN -> vazirmatn()
            Choice.SYSTEM, Choice.CUSTOM -> null
        }
    }

    /** One of the app's own fonts, or the phone's. The user's font file goes. */
    fun set(context: Context, c: Choice) {
        show(c)
        fontFile(context).delete()
        val e = prefs(context).edit()
        KEYS.values.forEach { e.remove(it) }
        e.remove(KEY_NAME).putBoolean(KEYS.getValue(c), true).apply()
    }

    /** A font file is a few hundred KB; anything far past that is not a font we want to load. */
    private const val MAX_BYTES = 12L * 1024 * 1024

    fun init(context: Context) {
        val p = prefs(context)
        val name = p.getString(KEY_NAME, null)
        if (name != null) {
            val f = fontFile(context)
            val fam = if (f.exists()) load(f) else null
            if (fam != null) { choice.value = Choice.CUSTOM; family.value = fam; customName.value = name; return }
            // Unreadable now (a corrupt copy): drop the choice and fall through to the default.
            f.delete(); p.edit().remove(KEY_NAME).apply()
        }
        show(KEYS.entries.firstOrNull { p.getBoolean(it.value, false) }?.key ?: defaultFor(AppLocale.effective().language))
    }

    internal fun defaultFor(language: String): Choice = if (language == "vi") Choice.FLEX else Choice.FIGTREE

    /**
     * Adopt the font at [uri]. Returns false when it is not a usable font file, in which case
     * nothing changes - the file is validated by actually LOADING it before it is adopted, because
     * a rejected font that silently leaves the app in the system face reads as "the button did
     * nothing", and a corrupt one adopted blind would render every screen in the fallback face.
     */
    fun setCustom(context: Context, uri: Uri, displayName: String): Boolean {
        val tmp = File(context.filesDir, "fonts/incoming.tmp")
        tmp.parentFile?.mkdirs()
        val copied = runCatching {
            context.contentResolver.openInputStream(uri).use { input ->
                if (input == null) return false
                var total = 0L
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_BYTES) return@runCatching false
                        out.write(buf, 0, n)
                    }
                }
                total > 0
            }
        }.getOrDefault(false)
        if (!copied) { tmp.delete(); return false }
        val fam = load(tmp)
        if (fam == null) { tmp.delete(); return false }
        if (!app.vela.core.util.AtomicFiles.replace(tmp, fontFile(context))) return false
        choice.value = Choice.CUSTOM
        family.value = fam
        customName.value = displayName
        val e = prefs(context).edit().putString(KEY_NAME, displayName)
        KEYS.values.forEach { e.remove(it) }
        e.apply()
        return true
    }

    /**
     * null when the file is not a font the platform can parse. Compose's `Font(File)` does NOT
     * throw on bad data on API 26+: the platform builder returns null and Compose only finds out
     * at first draw, with an IllegalStateException in every screen that draws text. A PDF picked
     * by mistake was therefore adopted, persisted, re-adopted at the next launch, and the app
     * could not start until its data was cleared. So the platform builder is asked FIRST, on the
     * same file, and only a font it can actually build is wrapped for Compose.
     */
    private fun load(f: File): FontFamily? = runCatching {
        if (f.length() <= 0L) return null
        android.graphics.Typeface.Builder(f).build() ?: return null
        FontFamily(androidx.compose.ui.text.font.Font(f))
    }.getOrNull()

    private fun fontFile(c: Context) = File(c.filesDir, "fonts/ui.ttf")
    private fun prefs(c: Context) = c.getSharedPreferences("vela_settings", Context.MODE_PRIVATE)
    private const val KEY_NAME = "ui_font_name"
    private val KEYS = mapOf(
        Choice.FIGTREE to "ui_font_figtree", Choice.FLEX to "ui_font_flex",
        Choice.VAZIRMATN to "ui_font_vazirmatn", Choice.SYSTEM to "ui_font_system",
    )
}
