package app.vela.ui.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.vela.BuildConfig
import app.vela.R
import app.vela.core.data.EngineFuel
import app.vela.core.data.RoadBadges
import app.vela.core.data.VehicleKind
import app.vela.core.nav.SpokenDetail.Mode
import app.vela.media.NowPlaying
import app.vela.net.TorLink
import app.vela.ui.*
import app.vela.ui.map.MapUiState
import app.vela.ui.theme.AppTheme
import app.vela.ui.theme.MapThemeMode
import app.vela.ui.theme.ThemeMode
import app.vela.wallet.ZapWallet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.NumberFormat

// The second line of a settings row: how it is set now. A row that opens a page or opens in place
// says it, so most of the time nobody has to open it.

@Composable
private fun line(vararg parts: Int?): String = parts.filterNotNull().map { stringResource(it) }.joinToString(" · ")

private infix fun Boolean.then(@StringRes text: Int): Int? = if (this) text else null

// ---- The hub ----

/** What stands between the driver and Google right now. */
@Composable
internal fun privacyLine(): String = when {
    GoogleFree.on.value -> stringResource(R.string.set_google_off)
    !HideAddress.on.value -> stringResource(R.string.set_tor_off)
    HideAddress.paused.value -> stringResource(R.string.set_tor_paused)
    TorLink.state.value == TorLink.State.CONNECTED -> stringResource(R.string.set_tor_on)
    TorLink.state.value == TorLink.State.CONNECTING ->
        TorLink.percent.value.let { if (it in 1..99) stringResource(R.string.set_tor_starting_percent, it) else stringResource(R.string.set_tor_starting) }
    else -> stringResource(R.string.set_tor_waits)
}

@Composable
internal fun zapsLine(): String = when {
    // A wallet that holds sats says so, whatever else is off.
    ZapWallet.on.value && (ZapWallet.balance.value > 0 || zapsOn() && !RoadZap.ownWallet.value) ->
        stringResource(R.string.set_zaps_wallet, NumberFormat.getIntegerInstance().format(ZapWallet.balance.value))
    !zapsOn() -> stringResource(R.string.set_zaps_off)
    RoadZap.ownWallet.value && RoadZap.wallet.value != null -> stringResource(R.string.set_zaps_own)
    else -> stringResource(R.string.set_zaps_none)
}

private fun zapsOn(): Boolean = RoadReport.on.value && RoadZap.sats.value > 0

@Composable
internal fun reportsLine(): String {
    val context = LocalContext.current
    if (!RoadReport.on.value) return stringResource(R.string.set_reports_off)
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { RoadBadge.load(context) } }
    val badges = RoadBadge.tally.value.let { t -> RoadBadges.Badge.entries.count { t.have(it) >= it.goal } }
    return if (badges == 0) stringResource(R.string.set_reports_on) else pluralStringResource(R.plurals.set_reports_badges, badges, badges)
}

/** A download shows here too: the voice list can be closed. */
@Composable
internal fun voiceLine(state: MapUiState): String = when {
    state.voiceDownloadingId != null && state.voiceInstalling -> stringResource(R.string.settings_voice_search_installing)
    state.voiceDownloadingId != null -> stringResource(R.string.settings_voice_search_downloading, ((state.voiceDownloadPct ?: 0f) * 100).toInt())
    state.voiceMuted -> stringResource(if (state.voiceAlertsOnly) R.string.set_voice_alerts else R.string.set_voice_off)
    else -> stringResource(if (SpokenRoadNames.on.value) R.string.set_voice_names else R.string.set_voice_on)
}

@Composable
internal fun carLine(): String = stringResource(if (CarSpeed.on.value && SpeedDisplay.on.value) R.string.set_car_speed else R.string.set_car_auto)

@Composable
internal fun mapLine(): String = line(
    if (Traffic.on.value && !GoogleFree.on.value) R.string.set_traffic_on else R.string.set_traffic_off,
    if (NorthLock.on.value) R.string.set_north_up else TurnWithTravel.on.value then R.string.set_turns_with_you,
)

@Composable
internal fun placesLine(): String = stringResource(
    when {
        GoogleFree.on.value -> R.string.set_content_no_google
        LoadPhotos.on.value && ShowReviews.on.value ->
            if (PhotosOnTap.on.value && ReviewsOnTap.on.value) R.string.set_content_tap else R.string.set_content_all
        LoadPhotos.on.value -> R.string.set_content_photos
        ShowReviews.on.value -> R.string.set_content_reviews
        else -> R.string.set_content_none
    },
)

@Composable
internal fun savedLine(state: MapUiState): String {
    val n = state.saved.size
    return listOfNotNull(
        if (state.home != null) stringResource(R.string.shortcut_home) else null,
        if (state.work != null) stringResource(R.string.shortcut_work) else null,
        if (n > 0) pluralStringResource(R.plurals.set_saved_places, n, n) else null,
    ).joinToString(" · ").ifEmpty { stringResource(R.string.set_saved_none) }
}

/** The names of the regions on the phone: two of them, or how many there are. */
@Composable
internal fun offlineLine(state: MapUiState): String {
    val ids = state.routingInstalledIds
    if (ids.isEmpty()) return stringResource(R.string.set_offline_none)
    val names = state.routingRegions.filter { it.id in ids }.map { it.name }
    return if (names.size == ids.size && names.size <= 2) names.joinToString(" · ") else pluralStringResource(R.plurals.set_offline_regions, ids.size, ids.size)
}

@Composable
internal fun lookLine(): String = listOf(
    lightLine(),
    AppLocale.endonym(AppLocale.language.value.ifBlank { AppLocale.deviceDefaultSupported() }),
    if (Units.imperial.value) "mi" else "km",
).joinToString(" · ")

@Composable
internal fun updateLine(state: MapUiState): String {
    val context = LocalContext.current
    val have = BuildConfig.VERSION_NAME
    state.updateDownloadPct?.let { return stringResource(R.string.update_downloading, it) }
    state.updateInfo?.let { return stringResource(R.string.set_update_ready, it.versionName) }
    val prefs = context.getSharedPreferences("vela_settings", Context.MODE_PRIVATE)
    return stringResource(if (knownNewest(prefs, System.currentTimeMillis())) R.string.set_update_newest else R.string.set_update_have, have)
}

/** Only a check of the last day that found nothing newer makes this version the newest. */
internal fun knownNewest(prefs: SharedPreferences, now: Long): Boolean =
    now - prefs.getLong("update_none_ms", 0L) in 0..26 * 60 * 60_000L

// ---- The lines that open in place ----

@Composable
internal fun zapAmountLine(): String =
    RoadZap.sats.value.let { if (it == 0) stringResource(R.string.set_zaps_off) else stringResource(R.string.set_zaps_amount_state, it) }

@Composable
internal fun zapPayerLine(): String = line(if (RoadZap.ownWallet.value) R.string.set_zaps_own_wallet else R.string.set_zaps_in_app)

@Composable
internal fun zapWalletLine(): String =
    if (ZapWallet.on.value) app.vela.ui.settings.sections.withDollars(stringResource(R.string.zap_wallet_balance, ZapWallet.balance.value), ZapWallet.balance.value) else stringResource(R.string.set_zaps_none)

@Composable
internal fun zapReceiveLine(): String = RoadZap.receive.value.let { to ->
    when {
        to == null -> stringResource(R.string.set_zaps_receive_none)
        ZapWallet.on.value && to == ZapWallet.address.value -> stringResource(R.string.set_zaps_receive_here)
        else -> to
    }
}

@Composable
internal fun speedLine(): String = line(
    if (SpeedDisplay.on.value) R.string.set_speed_shown else R.string.set_speed_hidden,
    SpeedingAlert.on.value then R.string.set_speed_alert,
)

@Composable
internal fun camerasLine(): String {
    val speed = SpeedCams.on.value || RoadEventAlert.radar.value
    val plates = Flock.on.value || FlockRouteAlert.on.value || FlockNavAlert.any
    if (!speed && !plates) return stringResource(R.string.set_cameras_none)
    return line(
        speed then R.string.set_cameras_speed,
        (SpeedCams.on.value && SpeedCamWarn.on.value) then R.string.set_cameras_loud,
        plates then R.string.set_cameras_plates,
    ).replaceFirstChar { it.uppercase() }
}

@Composable
internal fun aheadLine(): String = line(
    RoadEventAlert.works.value then R.string.set_ahead_works,
    BridgeAlert.on.value then R.string.set_ahead_bridges,
    RoadReport.on.value then R.string.set_ahead_reports,
).ifEmpty { stringResource(R.string.set_ahead_none) }.replaceFirstChar { it.uppercase() }

/** An unpaid toll comes before how the tolls are set. */
@Composable
internal fun tollsLine(): String {
    val dues by OpenTollWatch.dues.collectAsState()
    if (dues.isNotEmpty()) return stringResource(R.string.open_toll_title, OpenTollWatch.roads(dues))
    return line(if (TollWarning.on.value) R.string.set_tolls_ask else R.string.set_tolls_silent)
}

@Composable
internal fun vehicleLine(): String = listOfNotNull(
    stringResource(vehicleName(MyVehicle.kind.value)),
    stringResource(fuelName(MyVehicle.fuel.value)),
    MyVehicle.sticker.value?.code?.takeIf { it.startsWith("V") }?.let { stringResource(R.string.set_vehicle_critair, it.drop(1)) },
).joinToString(" · ")

@StringRes
internal fun vehicleName(k: VehicleKind): Int = when (k) {
    VehicleKind.CAR -> R.string.vehicle_car
    VehicleKind.MOTORCYCLE -> R.string.vehicle_motorcycle
    VehicleKind.VAN -> R.string.vehicle_van
    VehicleKind.CAMPER -> R.string.vehicle_camper
    VehicleKind.LARGE -> R.string.vehicle_large
}

@StringRes
internal fun fuelName(f: EngineFuel): Int = when (f) {
    EngineFuel.GASOLINE -> R.string.fuel_gasoline
    EngineFuel.DIESEL -> R.string.fuel_diesel
    EngineFuel.E85 -> R.string.fuel_e85
    EngineFuel.ELECTRIC -> R.string.fuel_electric
}

@Composable
internal fun routesLine(rechecks: Boolean): String = line(
    when {
        !rechecks -> R.string.set_routes_never
        FasterRouteAuto.accept.value -> R.string.set_routes_take
        else -> R.string.set_routes_offer
    },
)

@Composable
internal fun turnCardLine(): String = line(if (RoadNumbers.on.value) R.string.set_turn_numbers else R.string.set_turn_names)

@Composable
internal fun driveMapLine(): String = line(if (NavNorthUp.on.value) R.string.set_drive_north else R.string.set_drive_turns)

@Composable
internal fun phoneLine(staysOn: Boolean): String = line(
    if (staysOn) R.string.set_phone_on else R.string.set_phone_sleeps,
    LockScreenNav.on.value then R.string.set_phone_lock,
)

@Composable
internal fun musicLine(): String = line(
    when {
        !NowPlaying.on.value -> R.string.set_music_off
        NowPlaying.jumps.value -> R.string.set_music_jumps
        else -> R.string.set_music_on
    },
)

@Composable
internal fun linksLine(): String = line(
    when (LinkAction.mode.value) {
        LinkAction.DIRECTIONS -> R.string.settings_link_action_directions
        LinkAction.START -> R.string.settings_link_action_start
        else -> R.string.settings_link_action_place
    },
)

@Composable
internal fun voiceSaysLine(): String {
    val detail = stringResource(
        when (SpokenDetail.mode.value) {
            Mode.FULL -> R.string.settings_spoken_detail_full
            Mode.BRIEF -> R.string.settings_spoken_detail_brief
            Mode.EXITS -> R.string.settings_spoken_detail_exits
        },
    )
    return if (SpokenRoadNames.on.value) stringResource(R.string.set_voice_says_names, detail) else detail
}

@Composable
internal fun layersLine(): String = line(
    TransitLayer.on.value then R.string.set_layers_transit,
    BikeShareLayer.on.value then R.string.set_layers_bikes,
    Topography.on.value then R.string.set_layers_hills,
).ifEmpty { stringResource(R.string.set_layers_none) }.replaceFirstChar { it.uppercase() }

@Composable
internal fun buildingsLine(): String = line(if (Buildings3d.on.value) R.string.set_buildings_3d else R.string.set_buildings_flat)

@Composable
internal fun colorsLine(): String = line(
    when (AppTheme.mapMode.value) {
        MapThemeMode.FOLLOW -> R.string.set_colors_follow
        MapThemeMode.LIGHT -> R.string.settings_theme_light
        MapThemeMode.DARK -> R.string.settings_theme_dark
        MapThemeMode.AMOLED -> R.string.settings_theme_amoled
        MapThemeMode.AUTO -> R.string.settings_theme_auto
    },
)

@Composable
internal fun namesLine(): String = line(
    when (MapNames.mode.value) {
        MapNames.ENGLISH_LOCAL -> R.string.settings_map_names_english_local
        MapNames.LOCAL -> R.string.settings_map_names_local
        MapNames.LOCAL_ENGLISH -> R.string.settings_map_names_local_english
        else -> R.string.settings_map_names_english_latin
    },
)

@Composable
internal fun movesLine(): String = line(
    when {
        NorthLock.on.value -> R.string.set_drive_north
        TurnWithTravel.on.value -> R.string.set_turns_with_you
        else -> R.string.set_moves_free
    },
).replaceFirstChar { it.uppercase() }

@Composable
internal fun opensLine(homeSet: Boolean): String = line(
    when (shownStartMode(StartView.mode.value, homeSet, StartView.place.value != null)) {
        StartView.LAST -> R.string.settings_start_view_last
        StartView.HOME -> R.string.shortcut_home
        StartView.PLACE -> R.string.settings_start_view_place
        StartView.DRIVE -> R.string.settings_start_view_drive
        else -> R.string.settings_start_view_here
    },
)

@Composable
internal fun parkingLine(): String = line(
    when {
        AutoParking.on.value -> R.string.set_parking_auto
        ParkingButton.on.value -> R.string.set_parking_button
        else -> R.string.set_parking_none
    },
)

@Composable
internal fun buttonsLine(): String = line(
    when (CategoryChipsPref.mode.value) {
        CategoryChipsPref.Mode.ROW -> R.string.set_buttons_row
        CategoryChipsPref.Mode.BUTTON -> R.string.set_buttons_one
        CategoryChipsPref.Mode.HIDDEN -> R.string.set_buttons_none
    },
)

@Composable
internal fun placesOnMapLine(): String = line(
    when (MapPoiPrefs.effectiveSource) {
        MapPoiPrefs.SOURCE_GOOGLE -> R.string.settings_places_source_google
        MapPoiPrefs.SOURCE_BOTH -> R.string.settings_places_source_both
        else -> R.string.settings_places_source_open
    },
)

@Composable
internal fun resultsLine(): String = line(if (ContactsSearch.enabled.value) R.string.set_results_contacts else R.string.set_results_places)

@Composable
internal fun speakLine(state: MapUiState): String {
    val engine = app.vela.voice.AsrEngine.entries.firstOrNull { it.id == state.asrActiveId && it.id in state.asrInstalledIds }
    return when {
        !VoiceSearch.enabled.value -> stringResource(R.string.set_speak_off)
        engine != null && VoiceSearch.engine.value != VoiceSearch.Engine.SYSTEM -> stringResource(R.string.set_speak_phone, engine.displayName)
        else -> stringResource(R.string.set_speak_app)
    }
}

@Composable
internal fun lightLine(): String = line(
    when (AppTheme.mode.value) {
        ThemeMode.SYSTEM -> R.string.set_look_phone
        ThemeMode.LIGHT -> R.string.settings_theme_light
        ThemeMode.DARK -> R.string.settings_theme_dark
        ThemeMode.AMOLED -> R.string.settings_theme_amoled
        ThemeMode.AUTO -> R.string.settings_theme_auto
    },
)

@Composable
internal fun lettersLine(): String {
    val font = when (AppFont.choice.value) {
        AppFont.Choice.FIGTREE -> "Figtree"
        AppFont.Choice.FLEX -> "Google Sans Flex"
        AppFont.Choice.VAZIRMATN -> "Vazirmatn"
        AppFont.Choice.SYSTEM -> stringResource(R.string.set_font_phone)
        AppFont.Choice.CUSTOM -> AppFont.customName.value.orEmpty()
    }
    return "$font · ${Math.round(UiScale.factor.value * 100)}%"
}

@Composable
internal fun languageLine(): String =
    AppLocale.language.value.let { if (it.isBlank()) stringResource(R.string.set_look_phone) else AppLocale.endonym(it) }

@Composable
internal fun unitsLine(): String = line(
    if (Units.imperial.value) R.string.settings_units_imperial else R.string.settings_units_metric,
    when (Clock24.mode.value) {
        "12" -> R.string.settings_clock_12
        "24" -> R.string.settings_clock_24
        else -> null
    },
)

/** How many times Google was asked today. */
@Composable
internal fun askedLine(): String {
    val n = remember { app.vela.diag.GoogleUsageStore.today().sumOf { it.second } }
    return pluralStringResource(R.plurals.set_asked_state, n, n)
}

@Composable
internal fun sessionLine(): String = line(
    when (app.vela.web.SessionRotation.mode.value) {
        app.vela.web.SessionRotation.DAY -> R.string.set_session_day
        app.vela.web.SessionRotation.LAUNCH -> R.string.set_session_start
        else -> R.string.set_session_week
    },
)

/** Do Google Maps links open here? */
@Composable
internal fun mapsLinksLine(state: Int): String = line(
    when (state) {
        2 -> R.string.set_links_state_on
        1 -> R.string.set_links_state_some
        else -> R.string.set_links_state_off
    },
)
