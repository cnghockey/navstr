package app.vela.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.ui.dpadAutoFocus // D-pad-only operation (docs/dpad.md)
import app.vela.ui.dpadClickable
import app.vela.ui.dpadFieldEscape
import app.vela.ui.dpadHighlight
import app.vela.ui.icons.SymOutlined
import app.vela.ui.map.MapUiState
import app.vela.ui.theme.NavStrOrange
import androidx.compose.foundation.shape.RoundedCornerShape as DpadShape

/**
 * The first page of Settings: what Google gets on top, then the pages in cards by subject, each row
 * with how things are set now ([SettingRow]). The round button beside the title finds a setting by
 * its name and opens the page, and the line, that holds it.
 *
 * D-pad: each row is ONE focus stop. On first open the scaffold focuses Back; when returning from a
 * page the hub restores focus to the row you came from ([returnTo]) instead.
 */
@Composable
internal fun SettingsHub(
    state: MapUiState,
    returnTo: SettingsSection?,
    onOpen: (SettingsSection, String?) -> Unit,
    onBack: () -> Unit,
) {
    val returnFocus = remember { FocusRequester() }
    var finding by rememberSaveable { mutableStateOf(false) }
    BackHandler(finding && LocalSettingsPageActive.current) { finding = false }
    // A page opened from another page (Backup, from More) comes back to that one's row.
    val back = returnTo?.let { it.parent ?: it }
    SettingsScaffold(
        title = stringResource(R.string.settings_title),
        onBack = { if (finding) finding = false else onBack() },
        autoFocusBack = back == null,
        action = if (finding) HeaderAction(SymOutlined.Close, stringResource(R.string.place_close)) { finding = false }
        else HeaderAction(SymOutlined.Search, stringResource(R.string.set_find)) { finding = true },
    ) { topRow ->
        if (finding) {
            FindASetting(topRow, onOpen)
            return@SettingsScaffold
        }
        @Composable
        fun Page(section: SettingsSection, icon: ImageVector, says: String, tint: Color = MaterialTheme.colorScheme.primary) {
            val m = if (section == back && LocalSettingsPageActive.current) Modifier.dpadAutoFocus(returnFocus) else Modifier
            SettingRow(icon, stringResource(section.title), says, m, tint) { onOpen(section, null) }
        }
        PrivacyCard(if (back == SettingsSection.PRIVACY && LocalSettingsPageActive.current) topRow.dpadAutoFocus(returnFocus) else topRow) { onOpen(SettingsSection.PRIVACY, null) }
        // A newer version comes before the rest, one tap from its button.
        state.updateInfo?.let { u ->
            SettingsGroup {
                SettingRow(SymOutlined.NewReleases, stringResource(R.string.update_available_title, u.versionName), stringResource(R.string.settings_hub_update_sub)) {
                    onOpen(SettingsSection.UPDATE, null)
                }
            }
        }
        SettingsGroup {
            Page(SettingsSection.ZAPS, SymOutlined.Bolt, zapsLine(), NavStrOrange)
            GroupDivider()
            Page(SettingsSection.ROAD_REPORTS, SymOutlined.Warning, reportsLine())
        }
        SettingsGroup {
            Page(SettingsSection.NAVIGATION, SymOutlined.Navigation, stringResource(R.string.settings_hub_navigation_sub))
            GroupDivider()
            Page(SettingsSection.VOICE, SymOutlined.VolumeUp, voiceLine(state))
            GroupDivider()
            Page(SettingsSection.ANDROID_AUTO, SymOutlined.DirectionsCar, carLine())
        }
        SettingsGroup {
            Page(SettingsSection.MAP, SymOutlined.Map, mapLine())
            GroupDivider()
            Page(SettingsSection.SEARCH, SymOutlined.Search, placesLine())
            GroupDivider()
            Page(SettingsSection.SAVED_PLACES, SymOutlined.Star, savedLine(state))
            GroupDivider()
            Page(SettingsSection.OFFLINE, SymOutlined.CloudDownload, offlineLine(state))
        }
        SettingsGroup {
            Page(SettingsSection.APPEARANCE, SymOutlined.Contrast, lookLine())
            GroupDivider()
            Page(SettingsSection.UPDATE, SymOutlined.Refresh, updateLine(state))
            GroupDivider()
            Page(SettingsSection.MORE, SymOutlined.MoreHoriz, stringResource(R.string.set_more_state))
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** What stands between the driver and Google, in one word or two, and the way to the page about it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PrivacyCard(modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    FlowRow(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .then(modifier)
            .clip(DpadShape(28.dp))
            .background(scheme.primary)
            .dpadHighlight(DpadShape(28.dp))
            .dpadClickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.align(Alignment.CenterVertically).padding(end = 12.dp)) {
            Text(stringResource(R.string.set_privacy_card), style = MaterialTheme.typography.bodyMedium, color = scheme.onPrimary)
            Text(privacyLine(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = scheme.onPrimary)
        }
        Text(
            stringResource(R.string.set_google_gets),
            style = MaterialTheme.typography.labelLarge,
            color = scheme.primary,
            modifier = Modifier.align(Alignment.CenterVertically).background(scheme.onPrimary, CircleShape).padding(horizontal = 16.dp, vertical = 13.dp),
        )
    }
}

/** The search over every setting's name ([settingsSearchIndex]). */
@Composable
private fun ColumnScope.FindASetting(topRow: Modifier, onOpen: (SettingsSection, String?) -> Unit) {
    val context = LocalContext.current
    var typed by rememberSaveable { mutableStateOf("") }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
    OutlinedTextField(
        value = typed,
        onValueChange = { typed = it },
        singleLine = true,
        shape = CircleShape,
        colors = settingsFieldColors(),
        placeholder = { Text(stringResource(R.string.settings_search_hint)) },
        leadingIcon = { Icon(SymOutlined.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        // Back routes its DOWN here; UP/DOWN escape the field so the results stay reachable by key.
        modifier = topRow.focusRequester(field).fillMaxWidth().padding(vertical = 6.dp).dpadFieldEscape(),
    )
    if (typed.isBlank()) return
    // One setting with two entries (the car's settings, by both of its names) shows once.
    val found = settingsSearchIndex(app.vela.car.CarReadiness.enabled)
        .map { (label, section) -> context.getString(label) to section }
        .filter { it.first.contains(typed.trim(), ignoreCase = true) }
        .distinctBy { it.first.lowercase() to it.second }
        .take(10)
    if (found.isEmpty()) Hint(stringResource(R.string.settings_search_none))
    else SettingsGroup {
        found.forEachIndexed { i, (label, section) ->
            if (i > 0) GroupDivider()
            SettingRow(null, label, stringResource(section.title)) { onOpen(section, label) }
        }
    }
    Spacer(Modifier.height(24.dp))
}

/** The search index without the readiness check while its switch is off, nor the "Include places
 *  opening soon" row while the `openSoon` dial hides it. */
internal fun settingsSearchIndex(
    carReadiness: Boolean,
    openSoon: Boolean = app.vela.ui.OpenNowDefault.soonOffered(),
): List<Pair<Int, SettingsSection>> =
    SEARCH_INDEX.filter {
        (carReadiness || it.first !in CAR_READINESS_ROWS) && (openSoon || it.first != R.string.settings_open_soon)
    }

/** Rows of the Android Auto page's readiness check, found only with its switch on
 *  (`CarReadiness.enabled`, SPEC 10.6). The page's settings are found either way. */
private val CAR_READINESS_ROWS = setOf(R.string.car_check_unknown_title)

/**
 * Every setting's name with the page that has it: the pages themselves, the lines that open in place
 * with the settings in them ([SettingsFold.labels]), and the settings that stand on a page by
 * themselves, listed here. A new one of those gets its name here: the search only knows what is listed.
 */
private val SEARCH_INDEX: List<Pair<Int, SettingsSection>> =
    SettingsSection.entries.filter { it != SettingsSection.HUB }.map { it.title to it } +
        SettingsFold.entries.flatMap { f -> (listOf(f.title) + f.labels.toList()).distinct().map { it to f.page } } +
        listOf(
            // What Google gets
            R.string.settings_privacy to SettingsSection.PRIVACY,
            R.string.settings_google_free to SettingsSection.PRIVACY,
            R.string.hide_address to SettingsSection.PRIVACY,
            R.string.set_google_tor to SettingsSection.PRIVACY,
            R.string.set_google_direct to SettingsSection.PRIVACY,
            R.string.set_google_none to SettingsSection.PRIVACY,
            R.string.settings_google_free_links to SettingsSection.PRIVACY,
            R.string.settings_privacy_button to SettingsSection.PRIVACY,
            // Road reports and zaps
            R.string.settings_reports to SettingsSection.ZAPS,
            R.string.settings_road_reports to SettingsSection.ROAD_REPORTS,
            R.string.road_badges to SettingsSection.ROAD_REPORTS,
            // Voice
            R.string.settings_spoken_directions to SettingsSection.VOICE,
            // The car's screen
            R.string.set_car_auto to SettingsSection.ANDROID_AUTO,
            R.string.car_check_unknown_title to SettingsSection.ANDROID_AUTO,
            R.string.car_screen_group to SettingsSection.ANDROID_AUTO,
            R.string.settings_car_lanes to SettingsSection.ANDROID_AUTO,
            R.string.settings_car_route_bar to SettingsSection.ANDROID_AUTO,
            R.string.settings_car_speed to SettingsSection.ANDROID_AUTO,
            R.string.car_phone_map_setting to SettingsSection.ANDROID_AUTO,
            // Map
            R.string.settings_live_traffic to SettingsSection.MAP,
            // Offline
            R.string.settings_region_updates to SettingsSection.OFFLINE,
            R.string.settings_region_updates_metered_wifi to SettingsSection.OFFLINE,
            R.string.settings_offline_places_with_downloads to SettingsSection.OFFLINE,
            R.string.settings_offline_route_strip to SettingsSection.OFFLINE,
            R.string.settings_clear_map_cache to SettingsSection.OFFLINE,
            R.string.settings_delete_offline_all to SettingsSection.OFFLINE,
            R.string.settings_offline_map_area to SettingsSection.OFFLINE,
            R.string.settings_offline_cached_places to SettingsSection.OFFLINE,
            R.string.settings_storage_title to SettingsSection.OFFLINE,
            R.string.settings_downloaded_title to SettingsSection.OFFLINE,
            R.string.settings_routing_regions to SettingsSection.OFFLINE,
            R.string.settings_storage to SettingsSection.OFFLINE,
            // Saved places
            R.string.settings_export to SettingsSection.SAVED_PLACES,
            R.string.settings_import to SettingsSection.SAVED_PLACES,
            R.string.mapscreen_section_lists to SettingsSection.SAVED_PLACES,
            R.string.settings_parking_history to SettingsSection.SAVED_PLACES,
            R.string.settings_saved_routes to SettingsSection.SAVED_PLACES,
            // Look and language
            R.string.settings_page_transitions to SettingsSection.APPEARANCE,
            R.string.settings_app_name_title to SettingsSection.APPEARANCE,
            R.string.settings_app_name_generic to SettingsSection.APPEARANCE,
            // Update
            R.string.settings_version to SettingsSection.UPDATE,
            R.string.settings_update_auto to SettingsSection.UPDATE,
            R.string.settings_update_check_now to SettingsSection.UPDATE,
            R.string.settings_whatsnew to SettingsSection.UPDATE,
            R.string.whatsnew_show_after_updates to SettingsSection.UPDATE,
            R.string.keep_updating_title to SettingsSection.UPDATE,
            // Speed and memory
            R.string.settings_speech_preload to SettingsSection.PERFORMANCE,
            R.string.settings_full_place_load to SettingsSection.PERFORMANCE,
            R.string.settings_turn_declutter to SettingsSection.PERFORMANCE,
            R.string.settings_texture_render to SettingsSection.PERFORMANCE,
            // Logs and tests
            R.string.settings_share_diagnostics to SettingsSection.DIAGNOSTICS,
            R.string.settings_diag_redact to SettingsSection.DIAGNOSTICS,
            R.string.settings_save_trips to SettingsSection.DIAGNOSTICS,
            R.string.settings_name_trips to SettingsSection.DIAGNOSTICS,
            R.string.settings_trip_auto_clear to SettingsSection.DIAGNOSTICS,
            R.string.settings_demo_drive to SettingsSection.DIAGNOSTICS,
            R.string.settings_sim_location to SettingsSection.DIAGNOSTICS,
            R.string.settings_building_debug to SettingsSection.DIAGNOSTICS,
            R.string.settings_nav_trace to SettingsSection.DIAGNOSTICS,
            R.string.settings_gyro_turn to SettingsSection.DIAGNOSTICS,
            // About
            R.string.settings_support to SettingsSection.ABOUT,
            R.string.settings_built_on to SettingsSection.ABOUT,
            R.string.settings_map_data to SettingsSection.ABOUT,
        )
