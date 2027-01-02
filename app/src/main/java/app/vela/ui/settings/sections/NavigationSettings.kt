package app.vela.ui.settings.sections

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.core.data.CritAir
import app.vela.core.data.EngineFuel
import app.vela.core.data.VehicleKind
import app.vela.core.feedback.Haptics
import app.vela.core.model.TravelMode
import app.vela.ui.*
import app.vela.ui.icons.SymOutlined
import app.vela.ui.map.MapViewModel
import app.vela.ui.map.NavFraming
import app.vela.ui.map.PuckPicker
import app.vela.ui.map.navPuckBitmap
import app.vela.ui.map.puckPreviewBitmap
import app.vela.ui.settings.*
import androidx.compose.foundation.shape.RoundedCornerShape as DpadShape

/** Settings > Navigation: lines that open in place and the way to "Add my area", by what the driver would look for. */
@Composable
internal fun NavigationSettingsScreen(vm: MapViewModel, onBack: () -> Unit, onOpenReports: () -> Unit, onOpenArea: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("vela_settings", android.content.Context.MODE_PRIVATE) }
    var keepAwake by remember { mutableStateOf(prefs.getBoolean("keep_screen_on_nav", true)) }
    var rechecks by remember { mutableStateOf(vm.liveRechecksOn()) }
    SettingsScaffold(stringResource(R.string.settings_navigation), onBack) { topRow ->
        SettingsGroup {
            // The top focusable control: Back routes its DOWN here, UP from here goes back to Back.
            FoldRow(SettingsFold.SPEED, SymOutlined.Speed, speedLine(), topRow) { SpeedRows(vm) }
            GroupDivider()
            FoldRow(SettingsFold.CAMERAS, SymOutlined.SpeedCamera, camerasLine()) { CameraRows() }
            GroupDivider()
            FoldRow(SettingsFold.AHEAD, SymOutlined.Warning, aheadLine()) { AheadRows(vm, onOpenReports) }
            GroupDivider()
            SettingRow(SymOutlined.AddLocationAlt, stringResource(R.string.settings_add_area), areaLine(), onClick = onOpenArea)
        }
        SettingsGroup {
            FoldRow(SettingsFold.VEHICLE, SymOutlined.DirectionsCar, vehicleLine()) { VehicleRows() }
            GroupDivider()
            FoldRow(SettingsFold.TOLLS, SymOutlined.Toll, tollsLine()) { TollRows() }
            GroupDivider()
            FoldRow(SettingsFold.ROUTES, SymOutlined.AltRoute, routesLine(rechecks)) { RouteRows(vm) { rechecks = it } }
        }
        SettingsGroup {
            FoldRow(SettingsFold.TURN_CARD, SymOutlined.TurnLeft, turnCardLine()) { TurnCardRows() }
            GroupDivider()
            FoldRow(SettingsFold.DRIVE_MAP, SymOutlined.Map, driveMapLine()) { DriveMapRows() }
            GroupDivider()
            FoldRow(SettingsFold.PHONE, SymOutlined.Smartphone, phoneLine(keepAwake)) {
                PhoneRows(prefs, keepAwake) { on -> keepAwake = on; prefs.edit().putBoolean("keep_screen_on_nav", on).apply() }
            }
        }
        SettingsGroup {
            FoldRow(SettingsFold.MUSIC, SymOutlined.MusicNote, musicLine()) { MediaControlsRow() }
            GroupDivider()
            // What a location link from another app does (discussion #640).
            FoldRow(SettingsFold.LINKS, SymOutlined.Link, linksLine()) {
                listOf(
                    LinkAction.PLACE to R.string.settings_link_action_place,
                    LinkAction.DIRECTIONS to R.string.settings_link_action_directions,
                    LinkAction.START to R.string.settings_link_action_start,
                ).forEach { (key, label) -> SelectableRow(stringResource(label), LinkAction.mode.value == key, { LinkAction.set(context, key) }) }
                Hint(stringResource(R.string.settings_link_action_hint))
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** The speed and limit badge, phone and car (issue #625), and the three warnings about the limit. */
@Composable
private fun SpeedRows(vm: MapViewModel) {
    val context = LocalContext.current
    ToggleRow(
        label = stringResource(R.string.settings_speed_display),
        checked = SpeedDisplay.on.value,
        onCheckedChange = { SpeedDisplay.set(context, it); vm.refreshUpcomingSpeedLimit() },
        hint = stringResource(R.string.settings_speed_display_hint),
    )
    if (SpeedDisplay.on.value) {
        ToggleRow(
            label = stringResource(R.string.settings_speed_upcoming),
            checked = SpeedDisplay.upcomingOn.value,
            onCheckedChange = { SpeedDisplay.setUpcoming(context, it); vm.refreshUpcomingSpeedLimit() },
            hint = stringResource(R.string.settings_speed_upcoming_hint),
        )
        if (SpeedDisplay.upcomingOn.value) {
            fun setMeters(m: Int) {
                if (m == SpeedDisplay.upcomingMeters.value) return
                SpeedDisplay.setUpcomingMeters(context, m)
                vm.refreshUpcomingSpeedLimit()
            }
            val distM = SpeedDisplay.upcomingMeters.value
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(stringResource(R.string.settings_speed_upcoming_distance, formatDistance(distM.toDouble())), style = MaterialTheme.typography.bodyLarge)
                Slider(
                    value = distM.toFloat(),
                    onValueChange = { setMeters((Math.round(it / 50f) * 50)) },
                    valueRange = 100f..1000f,
                    steps = 17,
                    modifier = Modifier
                        .onKeyEvent { ev ->
                            if (ev.key == Key.DirectionLeft || ev.key == Key.DirectionRight) {
                                if (ev.type == KeyEventType.KeyDown) {
                                    setMeters((SpeedDisplay.upcomingMeters.value + if (ev.key == Key.DirectionRight) 50 else -50).coerceIn(100, 1000))
                                }
                                true
                            } else false
                        }
                        .dpadHighlight(DpadShape(12.dp)),
                )
            }
        }
    }
    // Over-the-limit voice alert (issue #404), off by default; the timing is in :core SpeedingAlerts.
    ToggleRow(
        label = stringResource(R.string.settings_speeding_alert),
        checked = SpeedingAlert.on.value,
        onCheckedChange = { SpeedingAlert.set(context, it) },
        hint = stringResource(R.string.settings_speeding_alert_hint),
    )
    // Before the limit ahead drops sharply (issue #857), off by default; the logic is in :core LimitDrops.
    ToggleRow(
        label = stringResource(R.string.settings_limit_drop_alert),
        checked = LimitDropAlert.on.value,
        onCheckedChange = { LimitDropAlert.set(context, it) },
        hint = stringResource(R.string.settings_limit_drop_alert_hint),
    )
    if (!LimitDropAlert.on.value) return
    val unit = if (Units.imperial.value) "mph" else "km/h"
    ChipChoices(
        title = stringResource(R.string.settings_limit_drop_min),
        choices = (if (Units.imperial.value) LimitDropAlert.MPH else LimitDropAlert.KMH).mapIndexed { i, v -> i to "$v $unit" },
        selected = { LimitDropAlert.level.intValue == it },
    ) { LimitDropAlert.setLevel(context, it) }
    ToggleRow(
        label = stringResource(R.string.settings_limit_drop_voice),
        checked = LimitDropAlert.voice.value,
        onCheckedChange = { LimitDropAlert.setVoice(context, it) },
        hint = stringResource(R.string.settings_limit_drop_voice_hint),
    )
}

/** What the drive says about the road ahead: works, bridges, the drivers' reports, lights, the bar. */
@Composable
private fun AheadRows(vm: MapViewModel, onOpenReports: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("vela_settings", android.content.Context.MODE_PRIVATE) }
    ToggleRow(
        label = stringResource(R.string.settings_road_works),
        checked = RoadEventAlert.works.value,
        onCheckedChange = { RoadEventAlert.setWorks(context, it) },
        hint = stringResource(R.string.settings_road_works_hint),
    )
    if (RoadEventAlert.works.value) NewYorkRoadsRow(vm)
    ToggleRow(
        label = stringResource(R.string.settings_bridge_openings),
        checked = BridgeAlert.on.value,
        onCheckedChange = { BridgeAlert.set(context, it) },
        hint = stringResource(R.string.settings_bridge_openings_hint),
    )
    ToggleRow(
        label = stringResource(R.string.settings_road_reports),
        checked = RoadReport.on.value,
        onCheckedChange = { RoadReport.set(context, it) },
        hint = stringResource(R.string.settings_road_reports_hint),
    )
    if (RoadReport.on.value) PageRow(stringResource(R.string.set_reports), stringResource(R.string.settings_reports_zaps_sub), onOpenReports)
    var trafficLights by remember { mutableStateOf(prefs.getBoolean("nav_traffic_lights", app.vela.ui.map.NAV_TRAFFIC_LIGHTS_DEFAULT)) }
    ToggleRow(
        label = stringResource(R.string.settings_traffic_lights),
        checked = trafficLights,
        onCheckedChange = { trafficLights = it; prefs.edit().putBoolean("nav_traffic_lights", it).apply() },
        hint = stringResource(R.string.settings_traffic_lights_hint),
    )
    // The bar of the road ahead (issue #228), off by default: the traffic color on the route line
    // covers some of the same ground.
    ToggleRow(
        label = stringResource(R.string.settings_route_bar),
        checked = RouteBarPref.on.value,
        onCheckedChange = { vm.setRouteBar(it) },
        hint = stringResource(R.string.settings_route_bar_hint),
    )
    // Off by default: a bar the driver turned on stays visible (issue #1058).
    if (RouteBarPref.on.value) ToggleRow(
        label = stringResource(R.string.settings_route_bar_hide_empty),
        checked = RouteBarPref.hideEmpty.value,
        onCheckedChange = { vm.setRouteBarHideEmpty(it) },
        hint = stringResource(R.string.settings_route_bar_hide_empty_hint),
    )
}

/** What the driver drives ([MyVehicle]): the rule of a low-emission zone and the fuel price shown first. */
@Composable
private fun VehicleRows() {
    val context = LocalContext.current
    ChipChoices(
        title = stringResource(R.string.settings_vehicle_kind),
        choices = VehicleKind.entries.map { it to stringResource(vehicleName(it)) },
        selected = { MyVehicle.kind.value == it },
        hint = stringResource(R.string.settings_vehicle_kind_hint),
    ) { MyVehicle.setKind(context, it) }
    ChipChoices(
        title = stringResource(R.string.settings_vehicle_fuel),
        choices = EngineFuel.entries.map { it to stringResource(fuelName(it)) },
        selected = { MyVehicle.fuel.value == it },
        hint = stringResource(R.string.settings_vehicle_fuel_hint),
    ) { MyVehicle.setFuel(context, it) }
    ChipChoices(
        title = stringResource(R.string.settings_critair),
        choices = CritAir.entries.map {
            it to when (it) {
                CritAir.ELECTRIC -> stringResource(R.string.critair_electric)
                CritAir.NONE -> stringResource(R.string.critair_none)
                else -> it.code.drop(1)
            }
        },
        selected = { MyVehicle.sticker.value == it },
        hint = stringResource(R.string.settings_critair_hint),
    ) { MyVehicle.setSticker(context, it) }
}

/** The tolls with no barrier still to pay, and whether a badge pays them. */
@Composable
private fun OpenTollRows() {
    val context = LocalContext.current
    val dues by OpenTollWatch.dues.collectAsState()
    dues.groupBy { it.paySite }.forEach { (site, here) ->
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.open_toll_title, OpenTollWatch.roads(here)), style = MaterialTheme.typography.bodyLarge)
            Text(OpenTollWatch.until(context, here), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { OpenTollWatch.openSite(context, site) }, modifier = Modifier.dpadHighlight(DpadShape(20.dp))) { Text(stringResource(R.string.open_toll_pay)) }
                TextButton(onClick = { OpenTollWatch.paid(context, listOf(site)) }, modifier = Modifier.dpadHighlight(DpadShape(20.dp))) { Text(stringResource(R.string.open_toll_paid)) }
            }
        }
    }
    ToggleRow(
        label = stringResource(R.string.settings_open_toll_badge),
        checked = MyVehicle.tollBadge.value,
        onCheckedChange = { MyVehicle.setTollBadge(context, it) },
        hint = stringResource(R.string.settings_open_toll_badge_hint),
    )
}

@Composable
private fun TollRows() {
    val context = LocalContext.current
    OpenTollRows()
    // Asks before a drive with tolls starts (issue #909), off by default.
    ToggleRow(
        label = stringResource(R.string.settings_toll_warning),
        checked = TollWarning.on.value,
        onCheckedChange = { TollWarning.set(context, it) },
        hint = stringResource(R.string.settings_toll_warning_hint),
    )
    NoTollRouteRow()
    // One row a road: each operator has its own transponder. The route chooser asks too.
    TollTransponder.NAMES.entries.forEachIndexed { i, (id, name) ->
        ToggleRow(
            label = stringResource(R.string.settings_toll_transponder) + " ($name)",
            checked = TollTransponder.has(id) == true,
            onCheckedChange = { TollTransponder.set(context, id, it) },
            hint = if (i == TollTransponder.NAMES.size - 1) stringResource(R.string.settings_toll_transponder_hint) else null,
        )
    }
    // Which E-ZPass the driver has, for the toll prices around New York.
    ChipChoices(
        title = stringResource(R.string.settings_toll_pass),
        choices = TollPass.OPTIONS.map {
            it to stringResource(
                when (it) {
                    TollPass.NEW_YORK -> R.string.settings_toll_pass_new_york
                    TollPass.NEW_JERSEY -> R.string.settings_toll_pass_new_jersey
                    TollPass.OTHER -> R.string.settings_toll_pass_other
                    else -> R.string.settings_toll_pass_none
                },
            )
        },
        selected = { TollPass.held.value == it },
        hint = stringResource(R.string.settings_toll_pass_hint),
    ) { TollPass.set(context, it) }
}

/** The route before and during the drive: the checks for a faster one, the detour a stop may cost, the chooser. */
@Composable
private fun RouteRows(vm: MapViewModel, onRechecks: (Boolean) -> Unit) {
    val context = LocalContext.current
    LiveRechecksRow(vm, onChange = onRechecks)
    ToggleRow(
        label = stringResource(R.string.settings_faster_auto),
        checked = FasterRouteAuto.accept.value,
        onCheckedChange = { FasterRouteAuto.set(context, it) },
        hint = stringResource(R.string.settings_faster_auto_hint),
    )
    // The least saving an unanswered offer is taken for (issue #1029). The minutes print as the
    // offer card prints its saving.
    if (FasterRouteAuto.accept.value) {
        ChipChoices(
            title = stringResource(R.string.settings_faster_auto_min),
            choices = FasterRouteAuto.MIN_SAVE_CHOICES.map { it to if (it == 0) stringResource(R.string.settings_faster_auto_min_any) else formatDuration(it * 60.0) },
            selected = { FasterRouteAuto.minSave.value == it },
        ) { FasterRouteAuto.setMinSave(context, it) }
        // Under a minimum, smaller savings are left out unless asked for (#1029).
        if (FasterRouteAuto.minSave.value > 0) ToggleRow(
            label = stringResource(R.string.settings_faster_offer_smaller),
            checked = FasterRouteAuto.offerSmaller.value,
            onCheckedChange = { FasterRouteAuto.setOfferSmaller(context, it) },
            hint = stringResource(R.string.settings_faster_auto_min_hint),
        )
    }
    ToggleRow(
        label = stringResource(R.string.settings_leave_wifi),
        checked = app.vela.net.LeavingWifi.on.value,
        onCheckedChange = { app.vela.net.LeavingWifi.set(context, it) },
        hint = stringResource(R.string.settings_leave_wifi_hint),
    )
    // How far off the route a search along it may reach: the list hides what costs more.
    ChipChoices(
        title = stringResource(R.string.settings_max_detour),
        choices = MaxDetour.OPTIONS.map { it to if (it == MaxDetour.OFF) stringResource(R.string.settings_max_detour_off) else formatDuration(it * 60.0) },
        selected = { MaxDetour.minutes.value == it },
        hint = stringResource(R.string.settings_max_detour_hint),
    ) { MaxDetour.set(context, it) }
    ToggleRow(
        label = stringResource(R.string.settings_route_picker),
        checked = RoutePicker.googleStyle.value,
        onCheckedChange = { RoutePicker.set(context, it) },
        hint = stringResource(R.string.settings_route_picker_hint),
    )
    // Safety over speed for a bike (issue #401), on by default.
    ToggleRow(
        label = stringResource(R.string.settings_bike_safe),
        checked = BikeSafe.on.value,
        onCheckedChange = { BikeSafe.set(context, it) },
        hint = stringResource(R.string.settings_bike_safe_hint),
    )
}

@Composable
private fun TurnCardRows() {
    val context = LocalContext.current
    // A numbered road goes by its number, not by a dedication name no sign shows (issue #836).
    ToggleRow(
        label = stringResource(R.string.settings_road_numbers),
        checked = RoadNumbers.on.value,
        onCheckedChange = { RoadNumbers.set(context, it) },
        hint = stringResource(R.string.settings_road_numbers_hint),
    )
    // The words on the turn card (#1008), on by default. The voice is separate.
    ToggleRow(
        label = stringResource(R.string.settings_turn_instruction_text),
        checked = TurnInstructionText.show.value,
        onCheckedChange = { TurnInstructionText.set(context, it) },
        hint = stringResource(R.string.settings_turn_instruction_text_hint),
    )
    ChoiceRows(
        R.string.settings_road_label,
        listOf(
            RoadLabel.BAR to R.string.settings_road_label_bar,
            RoadLabel.IN_BAR to R.string.settings_road_label_inbar,
            RoadLabel.PUCK to R.string.settings_road_label_puck,
            RoadLabel.OFF to R.string.settings_road_label_off,
        ),
        RoadLabel.mode.value,
    ) { RoadLabel.set(context, it) }
    Hint(stringResource(R.string.settings_road_label_hint))
}

/** How the map turns, what is drawn on the route, and the arrow or car that is the driver. */
@Composable
private fun DriveMapRows() {
    val context = LocalContext.current
    ToggleRow(
        label = stringResource(R.string.settings_nav_north_up),
        checked = NavNorthUp.on.value,
        onCheckedChange = { NavNorthUp.set(context, it) },
        hint = stringResource(R.string.settings_nav_north_up_hint),
    )
    // Zoom to the next turn (issue #781): heading-up only, the camera pulls out until the next
    // maneuver sits under the turn card (NavFraming, SPEC 4.7).
    ToggleRow(
        label = stringResource(R.string.settings_zoom_to_turn),
        checked = ZoomToTurn.on.value,
        onCheckedChange = { ZoomToTurn.set(context, it) },
        hint = stringResource(R.string.settings_zoom_to_turn_hint),
    )
    if (ZoomToTurn.on.value) {
        // The old turn toward a far turn (#1122), off by default: heading-up matches Google.
        ToggleRow(
            label = stringResource(R.string.settings_zoom_to_turn_yaw),
            checked = ZoomToTurn.turn.value,
            onCheckedChange = { ZoomToTurn.setTurn(context, it) },
            hint = stringResource(R.string.settings_zoom_to_turn_yaw_hint),
        )
        val floor = ZoomToTurn.floor.value.takeIf { it > 0.0 } ?: NavFraming.ZOOM_TURN_MIN
        ChipChoices(
            title = stringResource(R.string.settings_zoom_to_turn_floor),
            choices = listOf(
                R.string.settings_zoom_to_turn_floor_town,
                R.string.settings_zoom_to_turn_floor_region,
                R.string.settings_zoom_to_turn_floor_far,
            ).mapIndexed { i, label -> ZoomToTurn.FLOORS[i] to stringResource(label) },
            selected = { floor == it },
            hint = stringResource(R.string.settings_zoom_to_turn_floor_hint),
        ) { ZoomToTurn.setFloor(context, it) }
    }
    // Arrows on the route at the turns ahead (issue #804), on by default.
    ToggleRow(
        label = stringResource(R.string.settings_turn_arrows),
        checked = TurnArrows.on.value,
        onCheckedChange = { TurnArrows.set(context, it) },
        hint = stringResource(R.string.settings_turn_arrows_hint),
    )
    ToggleRow(
        label = stringResource(R.string.settings_route_trail),
        checked = RouteTrail.on.value,
        onCheckedChange = { RouteTrail.set(context, it) },
        hint = stringResource(R.string.settings_route_trail_hint),
    )
    ToggleRow(
        label = stringResource(R.string.settings_nav_tap_places),
        checked = MapPoiPrefs.navTapPlaces.value,
        onCheckedChange = { MapPoiPrefs.setNavTapPlaces(context, it) },
        hint = stringResource(R.string.settings_nav_tap_places_hint),
    )
    // Normal unless picked (issue #1125); the car screen follows it.
    ChoiceRows(
        R.string.settings_route_line_width,
        listOf(
            RouteLineWidth.NORMAL to R.string.settings_route_line_width_normal,
            RouteLineWidth.THICK to R.string.settings_route_line_width_thick,
            RouteLineWidth.EXTRA to R.string.settings_route_line_width_extra,
        ),
        RouteLineWidth.size.value,
    ) { RouteLineWidth.set(context, it) }
    Hint(stringResource(R.string.settings_route_line_width_hint))

    // The arrow, or a car in one of a few colors (discussion #611).
    ChoiceRows(R.string.settings_puck_shape, PuckPicker.SHAPES.map { (id, label) -> id to label }, PuckStyle.shape.value) { PuckStyle.setShape(context, it) }
    // What the drive will show, drawn by the same code: the cars as the 3D model they drive as.
    val key = PuckStyle.key()
    val preview = remember(key) {
        val shape = PuckStyle.shape.value
        if (shape == PuckStyle.SHAPE_ARROW) navPuckBitmap().asImageBitmap() else puckPreviewBitmap(shape, PuckStyle.carColor.value, 202).asImageBitmap()
    }
    Image(preview, contentDescription = null, modifier = Modifier.padding(start = 16.dp, top = 4.dp).size(64.dp))
    if (PuckStyle.isCar()) ChipChoices(
        title = null,
        choices = PuckPicker.CAR_COLORS.map { (id, label) -> id to stringResource(label) },
        selected = { PuckStyle.carColor.value == it },
    ) { PuckStyle.setCarColor(context, it) }
    Hint(stringResource(R.string.settings_puck_shape_hint))
    // Bigger for aging eyes, and a white disc so the arrow stands off the route line (issue #344).
    ChoiceRows(
        R.string.settings_puck_size,
        listOf(
            PuckStyle.SIZE_NORMAL to R.string.settings_puck_size_normal,
            PuckStyle.SIZE_LARGE to R.string.settings_puck_size_large,
            PuckStyle.SIZE_XL to R.string.settings_puck_size_xl,
        ),
        PuckStyle.size.value,
    ) { PuckStyle.setSize(context, it) }
    if (PuckStyle.shape.value == PuckStyle.SHAPE_ARROW) ChoiceRows(
        R.string.settings_puck_style,
        listOf(PuckStyle.STYLE_BLUE to R.string.settings_puck_style_open, PuckStyle.STYLE_WHITE to R.string.settings_puck_style_disc),
        PuckStyle.style.value,
    ) { PuckStyle.setStyle(context, it) }
    ToggleRow(
        label = stringResource(R.string.settings_fused_position),
        checked = FreeFused.on.value,
        onCheckedChange = { FreeFused.set(context, it) },
        hint = stringResource(R.string.settings_fused_position_hint),
    )
    TunnelBeaconsRow()
}

/** The phone during a drive: its screen, its buttons, and what a tap can do by accident. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhoneRows(prefs: android.content.SharedPreferences, keepAwake: Boolean, onKeepAwake: (Boolean) -> Unit) {
    val context = LocalContext.current
    ToggleRow(
        label = stringResource(R.string.settings_keep_screen_on),
        checked = keepAwake,
        onCheckedChange = onKeepAwake,
        hint = stringResource(R.string.settings_keep_screen_on_hint),
    )
    ToggleRow(
        label = stringResource(R.string.settings_lock_screen_nav),
        checked = LockScreenNav.on.value,
        onCheckedChange = { LockScreenNav.set(context, it) },
        hint = stringResource(R.string.settings_lock_screen_nav_hint),
    )
    // Lighting the screen for a turn shows the route only over the lock screen, so it goes with it.
    if (LockScreenNav.on.value) ToggleRow(
        label = stringResource(R.string.settings_wake_for_turns),
        checked = LockScreenNav.wake.value,
        onCheckedChange = { LockScreenNav.setWake(context, it) },
        hint = stringResource(R.string.settings_wake_for_turns_hint),
    )
    // Any number of the four, so chips of their own and not [ChipChoices].
    val vibrate = stringResource(R.string.settings_vibrate_on_turns)
    Column(Modifier.fillMaxWidth().settingsAnchor(vibrate).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(vibrate, style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val focus = remember { List(4) { FocusRequester() } }
            listOf(
                TravelMode.DRIVE to R.string.settings_mode_driving,
                TravelMode.WALK to R.string.settings_mode_walking,
                TravelMode.BICYCLE to R.string.settings_mode_cycling,
                TravelMode.TRANSIT to R.string.settings_mode_transit,
            ).forEachIndexed { i, (mode, label) ->
                var on by remember(mode) {
                    val default = if (!prefs.getBoolean(Haptics.KEY, true)) false else Haptics.defaultFor(mode)
                    mutableStateOf(prefs.getBoolean(Haptics.keyFor(mode), default))
                }
                FilterChip(
                    selected = on,
                    onClick = { on = !on; prefs.edit().putBoolean(Haptics.keyFor(mode), on).apply() },
                    label = { Text(stringResource(label)) },
                    shape = CircleShape,
                    modifier = Modifier.dpadHighlight(CircleShape).dpadRowSibling(focus, i),
                )
            }
        }
        Text(stringResource(R.string.settings_vibrate_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    // Ask before ending a drive (issue #624), off by default.
    ToggleRow(
        label = stringResource(R.string.settings_confirm_end_nav),
        checked = NavEndConfirm.on.value,
        onCheckedChange = { NavEndConfirm.set(context, it) },
        hint = stringResource(R.string.settings_confirm_end_nav_hint),
    )
    ToggleRow(
        label = stringResource(R.string.settings_pause_in_bar),
        checked = PauseInBar.on.value,
        onCheckedChange = { PauseInBar.set(context, it) },
        hint = stringResource(R.string.settings_pause_button_hint),
    )
    ToggleRow(
        label = stringResource(R.string.settings_prefer_buttons),
        checked = PreferButtons.on.value,
        onCheckedChange = { PreferButtons.set(context, it) },
        hint = stringResource(R.string.settings_prefer_zoom_buttons_hint),
    )
    ToggleRow(
        label = stringResource(R.string.settings_pip_turn_card),
        checked = PipTurnCard.on.value,
        onCheckedChange = { PipTurnCard.set(context, it) },
        hint = stringResource(R.string.settings_pip_turn_card_hint),
    )
    MapKeyRows()
}

/**
 * The drive's media strip ([app.vela.media.NowPlaying]). Turning it on opens Android's notification
 * access page when Vela lacks access; while it is on and access is off, a line says so with a
 * button to that page. The state is read again each time the screen resumes.
 */
@Composable
private fun MediaControlsRow() {
    val context = LocalContext.current
    var access by remember { mutableStateOf(app.vela.media.NowPlaying.hasAccess(context)) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                access = app.vela.media.NowPlaying.hasAccess(context)
                app.vela.media.NowPlaying.refresh(context)
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val openAccess = { app.vela.media.NowPlaying.openAccessSettings(context) }
    ToggleRow(
        label = stringResource(R.string.settings_media_controls),
        checked = app.vela.media.NowPlaying.on.value,
        onCheckedChange = {
            app.vela.media.NowPlaying.set(context, it)
            if (it && !access) openAccess()
        },
        hint = stringResource(R.string.settings_media_controls_hint),
    )
    if (app.vela.media.NowPlaying.on.value) {
        ToggleRow(
            label = stringResource(R.string.settings_media_jumps),
            checked = app.vela.media.NowPlaying.jumps.value,
            onCheckedChange = { app.vela.media.NowPlaying.setJumps(context, it) },
            hint = stringResource(R.string.settings_media_jumps_hint),
        )
    }
    if (app.vela.media.NowPlaying.on.value && !access) {
        Hint(stringResource(R.string.settings_media_controls_no_access))
        androidx.compose.foundation.layout.Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            androidx.compose.material3.FilledTonalButton(
                modifier = Modifier.dpadHighlight(androidx.compose.material3.ButtonDefaults.filledTonalShape),
                onClick = { openAccess() },
            ) { Text(stringResource(R.string.settings_media_controls_open_access)) }
        }
    }
}

/** The test that listens for tunnel beacons ([app.vela.ui.TunnelBeaconScan]), with what the last drive heard. */
@Composable
private fun TunnelBeaconsRow() {
    val context = LocalContext.current
    val scan = app.vela.ui.TunnelBeaconScan
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { ok -> if (ok) scan.set(context, true) }
    ToggleRow(
        label = stringResource(R.string.settings_tunnel_beacons),
        checked = scan.on.value,
        onCheckedChange = {
            if (it && !scan.allowed(context)) ask.launch(android.Manifest.permission.BLUETOOTH_SCAN) else scan.set(context, it)
        },
        hint = stringResource(R.string.settings_tunnel_beacons_hint),
    )
    if (scan.on.value) scan.last.value?.let { r ->
        Hint(
            when {
                r.beacons > 0 -> stringResource(R.string.tunnel_beacons_heard, r.beacons, r.tunnels)
                r.proven -> stringResource(R.string.tunnel_beacons_none, r.others ?: 0)
                else -> stringResource(R.string.tunnel_beacons_no_scan)
            },
        )
    }
}

/** The driver's own access to New York State's road works, which its DOT gives only on request. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun NewYorkRoadsRow(vm: MapViewModel) {
    val context = LocalContext.current
    val keys = app.vela.ui.RoadFeedKeys
    var status by remember { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(stringResource(R.string.settings_road_key_new_york), style = MaterialTheme.typography.bodyLarge)
        for (line in listOf(R.string.settings_road_keys_hint, status ?: if (keys.newYork.value) R.string.settings_road_key_kept else R.string.settings_road_key_none)) {
            Text(
                stringResource(line),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (keys.newYork.value) {
                androidx.compose.material3.FilledTonalButton(modifier = Modifier.dpadHighlight(CircleShape), onClick = { keys.remove(context); status = null }) { Text(stringResource(R.string.settings_road_key_remove)) }
            } else {
                androidx.compose.material3.FilledTonalButton(
                    modifier = Modifier.dpadHighlight(CircleShape),
                    onClick = {
                        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(NEW_YORK_FORM)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    },
                ) { Text(stringResource(R.string.settings_road_key_ask)) }
                androidx.compose.material3.FilledTonalButton(modifier = Modifier.dpadHighlight(CircleShape), onClick = { editing = true }) { Text(stringResource(R.string.settings_road_key_enter)) }
            }
        }
    }
    if (editing) {
        var name by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        app.vela.ui.VelaDialog(
            onDismissRequest = { editing = false },
            title = stringResource(R.string.settings_road_key_new_york),
            confirmText = stringResource(R.string.settings_road_key_check),
            onConfirm = {
                editing = false
                status = R.string.settings_road_key_checking
                vm.setNewYorkRoads(name.trim(), password.trim()) { status = it }
            },
            dismissText = stringResource(R.string.list_cancel),
            onDismiss = { editing = false },
        ) {
            androidx.compose.foundation.layout.Column {
                androidx.compose.material3.OutlinedTextField(
                    value = name, onValueChange = { name = it.take(120) }, singleLine = true,
                    label = { Text(stringResource(R.string.settings_road_key_name)) },
                    modifier = Modifier.fillMaxWidth().dpadHighlight().dpadFieldEscape(),
                )
                Spacer(Modifier.height(8.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = password, onValueChange = { password = it.take(120) }, singleLine = true,
                    label = { Text(stringResource(R.string.settings_road_key_password)) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password),
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().dpadHighlight().dpadFieldEscape(),
                )
            }
        }
    }
}

/** The request form New York State's file is given out through. */
private const val NEW_YORK_FORM = "https://docs.google.com/forms/d/e/1FAIpQLScnYcXUYMvsfsVw5pBs2l_oZCqczxaepFVlgEJAP4aP3aASjw/viewform"
