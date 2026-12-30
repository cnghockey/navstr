package app.vela.ui.settings.sections

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.core.data.tiles.MapStyle
import app.vela.ui.*
import app.vela.ui.icons.SymOutlined
import app.vela.ui.settings.*
import app.vela.ui.theme.AppTheme
import app.vela.ui.theme.MapThemeMode

/** Settings > Map: live traffic, then the lines about what the map shows, how it looks and how it moves. */
@Composable
internal fun MapSettingsScreen(onBack: () -> Unit, homeSet: Boolean = false) {
    val context = LocalContext.current
    SettingsScaffold(stringResource(R.string.settings_map), onBack) { topRow ->
        SettingsGroup {
            // The top focusable control: Back routes its DOWN here, UP from here goes back to Back.
            LiveTrafficRow(switchModifier = topRow)
        }
        SettingsGroup {
            FoldRow(SettingsFold.LAYERS, SymOutlined.Layers, layersLine()) { LayerRows() }
            GroupDivider()
            FoldRow(SettingsFold.BUILDINGS, SymOutlined.Apartment, buildingsLine()) { BuildingRows() }
            GroupDivider()
            FoldRow(SettingsFold.NAMES, SymOutlined.Signpost, namesLine()) {
                // Which name a road or place label shows (issue #738): English where OpenStreetMap has
                // one, then the basemap's machine romanization or the local script, or the local name alone.
                listOf(
                    MapNames.ENGLISH_LATIN to R.string.settings_map_names_english_latin,
                    MapNames.ENGLISH_LOCAL to R.string.settings_map_names_english_local,
                    MapNames.LOCAL to R.string.settings_map_names_local,
                    MapNames.LOCAL_ENGLISH to R.string.settings_map_names_local_english,
                ).forEach { (id, label) -> SelectableRow(stringResource(label), MapNames.mode.value == id, { MapNames.set(context, id) }) }
                Hint(stringResource(R.string.settings_map_names_hint))
            }
            GroupDivider()
            FoldRow(SettingsFold.COLORS, SymOutlined.Palette, colorsLine()) { ColorRows() }
        }
        SettingsGroup {
            FoldRow(SettingsFold.MOVES, SymOutlined.Explore, movesLine()) { MoveRows() }
            GroupDivider()
            FoldRow(SettingsFold.OPENS, SymOutlined.LocationSearching, opensLine(homeSet)) { StartViewRows(homeSet) }
        }
        SettingsGroup {
            FoldRow(SettingsFold.PARKING, SymOutlined.LocalParking, parkingLine()) {
                AutoParkingRows()
                ToggleRow(
                    label = stringResource(R.string.settings_parking_button),
                    checked = ParkingButton.on.value,
                    onCheckedChange = { ParkingButton.set(context, it) },
                    hint = stringResource(R.string.settings_parking_button_hint),
                )
            }
            GroupDivider()
            FoldRow(SettingsFold.BUTTONS, SymOutlined.Tune, buttonsLine()) { ButtonRows() }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun LayerRows() {
    val context = LocalContext.current
    ToggleRow(
        label = stringResource(R.string.settings_transit_layer),
        checked = TransitLayer.on.value,
        onCheckedChange = { TransitLayer.set(context, it) },
        hint = stringResource(R.string.settings_transit_layer_hint),
    )
    // Which kinds of line (discussion #648). Shown only while the lines are on.
    if (TransitLayer.on.value) {
        ToggleRow(stringResource(R.string.settings_transit_lines_metro), TransitLayer.metro.value, { TransitLayer.setMetro(context, it) })
        ToggleRow(stringResource(R.string.settings_transit_lines_trains), TransitLayer.trains.value, { TransitLayer.setTrains(context, it) })
    }
    ToggleRow(
        label = stringResource(R.string.settings_bike_share_layer),
        checked = BikeShareLayer.on.value,
        onCheckedChange = { BikeShareLayer.set(context, it) },
        hint = stringResource(R.string.settings_bike_share_layer_hint),
    )
    ToggleRow(
        label = stringResource(R.string.settings_topography),
        checked = Topography.on.value,
        onCheckedChange = { Topography.set(context, it) },
        hint = stringResource(R.string.settings_topography_hint),
    )
}

@Composable
private fun BuildingRows() {
    val context = LocalContext.current
    ToggleRow(
        label = stringResource(R.string.settings_buildings_3d),
        checked = Buildings3d.on.value,
        onCheckedChange = { Buildings3d.set(context, it) },
        hint = stringResource(R.string.settings_buildings_3d_hint),
    )
    ToggleRow(
        label = stringResource(R.string.settings_building_overlay),
        checked = BuildingOverlay.on.value,
        onCheckedChange = { BuildingOverlay.set(context, it) },
        hint = stringResource(R.string.settings_building_overlay_hint),
    )
    // How far out they appear (issue #329). Numbers come from OpenStreetMap and, in the US,
    // OpenAddresses, so a missing number is usually missing data.
    ChoiceRows(
        R.string.settings_house_numbers,
        listOf(
            HouseNumbers.NEAR to R.string.settings_house_numbers_near,
            HouseNumbers.NORMAL to R.string.settings_house_numbers_normal,
            HouseNumbers.FAR to R.string.settings_house_numbers_far,
            HouseNumbers.FURTHEST to R.string.settings_house_numbers_furthest,
        ),
        HouseNumbers.level.value,
    ) { HouseNumbers.set(context, it) }
    Hint(stringResource(R.string.settings_house_numbers_hint))
}

/** The map's own light and dark, apart from the app's (user 2026-09-28), then its look and colors. */
@Composable
private fun ColorRows() {
    val context = LocalContext.current
    listOf(
        MapThemeMode.FOLLOW to R.string.settings_map_theme_follow,
        MapThemeMode.LIGHT to R.string.settings_theme_light,
        MapThemeMode.DARK to R.string.settings_theme_dark,
        MapThemeMode.AMOLED to R.string.settings_theme_amoled,
        MapThemeMode.AUTO to R.string.settings_theme_auto, // by the sun under any app theme (issue #874)
    ).forEach { (mode, label) -> SelectableRow(stringResource(label), AppTheme.mapMode.value == mode, { AppTheme.setMap(context, mode) }) }
    Hint(stringResource(R.string.settings_map_theme_hint))
    // The app's own look, or one of OpenFreeMap's other styles as served (issue #750). The color
    // sets below apply to the app's own look only.
    ChipChoices(
        title = stringResource(R.string.settings_map_look),
        choices = MapStyle.entries.map {
            it to stringResource(
                when (it) {
                    MapStyle.LIBERTY -> R.string.settings_map_look_liberty
                    MapStyle.BRIGHT -> R.string.settings_map_look_bright
                    MapStyle.POSITRON -> R.string.settings_map_look_positron
                    MapStyle.FIORD -> R.string.settings_map_look_fiord
                    MapStyle.DARK -> R.string.settings_map_look_dark
                },
            )
        },
        selected = { MapLook.style.value == it },
        hint = stringResource(R.string.settings_map_look_hint),
    ) { MapLook.set(context, it) }
    if (MapLook.style.value.painted) ChipChoices(
        title = stringResource(R.string.settings_map_colors),
        choices = listOf(
            MapColors.CALM to stringResource(R.string.map_colors_calm),
            MapColors.MODERN to stringResource(R.string.settings_map_colors_modern),
            MapColors.CLASSIC to stringResource(R.string.settings_map_colors_classic),
            MapColors.CONTRAST to stringResource(R.string.settings_map_colors_contrast),
        ),
        selected = { MapColors.current() == it },
        hint = stringResource(R.string.settings_map_colors_hint),
    ) { MapColors.set(context, it) }
}

@Composable
private fun MoveRows() {
    val context = LocalContext.current
    ToggleRow(
        label = stringResource(R.string.settings_keep_north_up),
        checked = NorthLock.on.value,
        onCheckedChange = { NorthLock.set(context, it) },
        hint = stringResource(R.string.settings_keep_north_up_hint),
    )
    // Moot under "Keep north up", which holds every view north-up.
    if (!NorthLock.on.value) ToggleRow(
        label = stringResource(R.string.settings_turn_with_travel),
        checked = TurnWithTravel.on.value,
        onCheckedChange = { TurnWithTravel.set(context, it) },
        hint = stringResource(R.string.settings_turn_with_travel_hint),
    )
    ToggleRow(
        label = stringResource(R.string.settings_two_finger_tilt),
        checked = MapTilt.on.value,
        onCheckedChange = { MapTilt.set(context, it) },
        hint = stringResource(R.string.settings_two_finger_tilt_hint),
    )
    ToggleRow(
        label = stringResource(R.string.settings_smooth_zoom),
        checked = SmoothZoom.on.value,
        onCheckedChange = { SmoothZoom.set(context, it) },
        hint = stringResource(R.string.settings_smooth_zoom_hint),
    )
}

@Composable
private fun ButtonRows() {
    val context = LocalContext.current
    ToggleRow(
        label = stringResource(R.string.settings_layers_button),
        checked = LayersButton.on.value,
        onCheckedChange = { LayersButton.set(context, it) },
        hint = stringResource(R.string.settings_layers_button_hint),
    )
    // Under the search bar (issue #654): the row, one button, or none.
    ChoiceRows(
        R.string.settings_category_chips,
        listOf(
            CategoryChipsPref.Mode.ROW to R.string.settings_category_chips_row,
            CategoryChipsPref.Mode.BUTTON to R.string.settings_category_chips_button,
            CategoryChipsPref.Mode.HIDDEN to R.string.settings_category_chips_hidden,
        ),
        CategoryChipsPref.mode.value,
    ) { CategoryChipsPref.set(context, it) }
    Hint(stringResource(R.string.settings_category_chips_hint))
    // The locate and parking buttons' shape (issue #797): round, or square-cornered beside Material You apps.
    ChipChoices(
        title = stringResource(R.string.settings_map_buttons),
        choices = listOf(
            MapButtonShape.ROUND to stringResource(R.string.settings_map_buttons_round),
            MapButtonShape.SQUARE to stringResource(R.string.settings_map_buttons_square),
        ),
        selected = { MapButtonShape.mode.value == it },
        hint = stringResource(R.string.settings_map_buttons_hint),
    ) { MapButtonShape.set(context, it) }
}

/** "Where the map opens": the phone's position, the view the map was left on, Home (offered only
 *  while one is saved), or a view picked from the map as it is now. A choice whose target is gone
 *  shows as "Where I am", which is how the map then opens. */
@Composable
private fun StartViewRows(homeSet: Boolean) {
    val context = LocalContext.current
    val shown = app.vela.ui.shownStartMode(StartView.mode.value, homeSet, StartView.place.value != null)
    // Takes the view the map is on now, picks the option and says so.
    val useCurrent = {
        if (StartView.useLiveView(context)) {
            android.widget.Toast.makeText(context, context.getString(R.string.settings_start_view_saved), android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    SelectableRow(
        label = stringResource(R.string.settings_start_view_here),
        selected = shown == StartView.HERE,
        onClick = { StartView.set(context, StartView.HERE) },
    )
    SelectableRow(
        label = stringResource(R.string.settings_start_view_last),
        selected = shown == StartView.LAST,
        onClick = { StartView.set(context, StartView.LAST) },
    )
    if (homeSet) {
        SelectableRow(
            label = stringResource(R.string.shortcut_home),
            selected = shown == StartView.HOME,
            onClick = { StartView.set(context, StartView.HOME) },
        )
    }
    SelectableRow(
        label = stringResource(R.string.settings_start_view_place),
        selected = shown == StartView.PLACE,
        // The first pick takes the current view. After that the row keeps the saved one and the
        // button below replaces it.
        onClick = { if (StartView.place.value != null) StartView.set(context, StartView.PLACE) else useCurrent() },
    )
    androidx.compose.foundation.layout.Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        androidx.compose.material3.FilledTonalButton(
            modifier = Modifier.dpadHighlight(androidx.compose.material3.ButtonDefaults.filledTonalShape),
            onClick = useCurrent,
        ) { Text(stringResource(R.string.settings_start_view_use_current)) }
    }
    // Driving mode (issue #727): "Where I am" in the drive's layout, for a mounted phone or tablet.
    SelectableRow(
        label = stringResource(R.string.settings_start_view_drive),
        selected = shown == StartView.DRIVE,
        onClick = { StartView.set(context, StartView.DRIVE) },
    )
    Hint(stringResource(R.string.settings_start_view_hint))
}

/** "Save where I park" and its Bluetooth option (AutoParking). The Bluetooth option asks for
 *  Nearby devices (Android 12 and up), then for location all the time (Android 10 and up; from
 *  11 the system shows its settings page for that). Nearby devices refused leaves it off;
 *  location all the time refused leaves it on, saving only when Vela saw the drive. */
@Composable
private fun AutoParkingRows() {
    val context = LocalContext.current
    val ap = app.vela.ui.AutoParking
    fun granted(p: String) = androidx.core.content.ContextCompat.checkSelfPermission(context, p) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    val background = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { ap.setBluetooth(context, true) }
    fun askBackground() {
        if (android.os.Build.VERSION.SDK_INT >= 29 && !granted(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
            background.launch(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        } else {
            ap.setBluetooth(context, true)
        }
    }
    val nearby = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { ok ->
        if (ok) askBackground()
        else android.widget.Toast.makeText(context, R.string.settings_auto_parking_bt_denied, android.widget.Toast.LENGTH_LONG).show()
    }
    ToggleRow(
        label = stringResource(R.string.settings_auto_parking),
        checked = ap.on.value,
        onCheckedChange = { ap.set(context, it) },
        hint = stringResource(R.string.settings_auto_parking_hint),
    )
    if (ap.on.value) {
        ToggleRow(
            label = stringResource(R.string.settings_auto_parking_bt),
            checked = ap.bluetooth.value,
            onCheckedChange = { on ->
                when {
                    !on -> ap.setBluetooth(context, false)
                    android.os.Build.VERSION.SDK_INT >= 31 && !granted(android.Manifest.permission.BLUETOOTH_CONNECT) ->
                        nearby.launch(android.Manifest.permission.BLUETOOTH_CONNECT)
                    else -> askBackground()
                }
            },
            hint = stringResource(R.string.settings_auto_parking_bt_hint),
        )
    }
}
