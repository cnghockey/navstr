package app.vela.ui.settings

import androidx.annotation.StringRes
import app.vela.R
import java.util.Locale

/** Navigation matches routes case-insensitively: the map and its settings need separate paths. */
internal const val MAP_ROUTE = "main/map"

/** HUB is the first page; each other destination is one Settings page. A page with a [parent] has no
 *  row on the hub: its row is on the parent, and Back returns there. */
internal enum class SettingsSection(@StringRes val title: Int, val parent: SettingsSection? = null) {
    HUB(R.string.settings_title),
    PRIVACY(R.string.set_google_gets),
    ZAPS(R.string.set_zaps),
    ROAD_REPORTS(R.string.set_reports),
    NAVIGATION(R.string.settings_navigation),
    VOICE(R.string.settings_voice),
    ANDROID_AUTO(R.string.settings_android_auto),
    MAP(R.string.settings_map),
    SEARCH(R.string.settings_search),
    SAVED_PLACES(R.string.settings_saved_places),
    OFFLINE(R.string.settings_offline),
    APPEARANCE(R.string.settings_appearance),
    UPDATE(R.string.set_update),
    MORE(R.string.set_more),
    ADD_AREA(R.string.settings_add_area, NAVIGATION),
    QUICK_CHIPS(R.string.settings_quick_chips, SEARCH),
    BACKUP(R.string.settings_backup_title, MORE),
    PERFORMANCE(R.string.settings_performance, MORE),
    DIAGNOSTICS(R.string.settings_diagnostics, MORE),
    ABOUT(R.string.settings_about, MORE);

    val route: String get() = "settings/${name.lowercase(Locale.ROOT)}"
}
