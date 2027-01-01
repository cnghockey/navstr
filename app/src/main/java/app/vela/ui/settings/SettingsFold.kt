package app.vela.ui.settings

import android.content.Context
import androidx.annotation.StringRes
import app.vela.R
import app.vela.ui.settings.SettingsSection.APPEARANCE
import app.vela.ui.settings.SettingsSection.MAP
import app.vela.ui.settings.SettingsSection.NAVIGATION
import app.vela.ui.settings.SettingsSection.PRIVACY
import app.vela.ui.settings.SettingsSection.SEARCH
import app.vela.ui.settings.SettingsSection.VOICE
import app.vela.ui.settings.SettingsSection.ZAPS

/**
 * A line of a settings page that opens in place ([FoldRow]), with the labels of the settings in it.
 * The settings search is built from these labels ([settingsSearchIndex]), and a result opens the line
 * that holds it. A new setting in a line gets its label here.
 */
internal enum class SettingsFold(val page: SettingsSection, @StringRes val title: Int, @StringRes vararg val labels: Int) {
    ZAP_AMOUNT(ZAPS, R.string.set_zaps_amount, R.string.settings_road_zap),
    ZAP_PAYER(ZAPS, R.string.set_zaps_payer, R.string.zap_wallet_payer),
    ZAP_WALLET(ZAPS, R.string.set_zaps_wallet_title, R.string.zap_wallet),
    ZAP_RECEIVE(ZAPS, R.string.set_zaps_receive, R.string.settings_road_receive),
    ZAP_TEST(ZAPS, R.string.zap_self),

    SPEED(
        NAVIGATION, R.string.set_speed,
        R.string.settings_speed_display, R.string.settings_speed_upcoming, R.string.settings_speeding_alert, R.string.settings_limit_drop_alert,
        R.string.settings_limit_drop_min, R.string.settings_limit_drop_voice,
    ),
    CAMERAS(
        NAVIGATION, R.string.set_cameras,
        R.string.settings_speed_cams, R.string.settings_speed_cam_warn, R.string.settings_photo_radar, R.string.settings_flock,
        R.string.settings_flock_route_alert, R.string.settings_flock_detour, R.string.settings_flock_nav_card, R.string.settings_flock_nav_voice,
    ),
    AHEAD(
        NAVIGATION, R.string.set_ahead,
        R.string.settings_road_works, R.string.settings_bridge_openings, R.string.settings_road_reports, R.string.settings_traffic_lights,
        R.string.settings_route_bar, R.string.settings_route_bar_hide_empty,
    ),
    TOLLS(
        NAVIGATION, R.string.set_tolls,
        R.string.settings_toll_warning, R.string.settings_toll_option, R.string.settings_toll_transponder, R.string.settings_toll_pass,
        R.string.settings_open_toll_badge,
    ),
    VEHICLE(NAVIGATION, R.string.set_vehicle, R.string.settings_vehicle_kind, R.string.settings_vehicle_fuel, R.string.settings_critair),
    ROUTES(
        NAVIGATION, R.string.set_routes,
        R.string.settings_live_rechecks, R.string.settings_faster_auto, R.string.settings_faster_auto_min, R.string.settings_faster_offer_smaller,
        R.string.settings_leave_wifi, R.string.settings_max_detour, R.string.settings_route_picker, R.string.settings_bike_safe,
    ),
    TURN_CARD(
        NAVIGATION, R.string.set_turn_card,
        R.string.settings_road_numbers, R.string.settings_turn_instruction_text, R.string.settings_road_label,
    ),
    DRIVE_MAP(
        NAVIGATION, R.string.set_drive_map,
        R.string.settings_nav_north_up, R.string.settings_zoom_to_turn, R.string.settings_zoom_to_turn_yaw, R.string.settings_zoom_to_turn_floor,
        R.string.settings_turn_arrows, R.string.settings_route_trail, R.string.settings_route_line_width, R.string.settings_puck_shape,
        R.string.settings_puck_size, R.string.settings_puck_style, R.string.settings_nav_tap_places, R.string.settings_fused_position,
        R.string.settings_tunnel_beacons,
    ),
    PHONE(
        NAVIGATION, R.string.set_phone,
        R.string.settings_keep_screen_on, R.string.settings_lock_screen_nav, R.string.settings_wake_for_turns, R.string.settings_vibrate_on_turns,
        R.string.settings_confirm_end_nav, R.string.settings_pause_in_bar, R.string.settings_prefer_buttons, R.string.settings_pip_turn_card,
        R.string.settings_zoom_key_in, R.string.settings_zoom_key_out, R.string.settings_map_key_pan_up, R.string.settings_map_key_pan_down,
        R.string.settings_map_key_pan_left, R.string.settings_map_key_pan_right, R.string.settings_map_key_rotate_ccw,
        R.string.settings_map_key_rotate_cw, R.string.settings_map_key_select, R.string.settings_map_keys_keypad, R.string.settings_map_keys_crosshair,
    ),
    MUSIC(NAVIGATION, R.string.set_music, R.string.settings_media_controls, R.string.settings_media_jumps),
    LINKS(NAVIGATION, R.string.settings_link_action),

    VOICE_SAYS(VOICE, R.string.set_voice_says, R.string.settings_spoken_road_names, R.string.settings_spoken_detail),
    VOICE_WHICH(VOICE, R.string.set_voice_which, R.string.settings_voice_test, R.string.settings_voice_volume),
    VOICE_LIBRARY(VOICE, R.string.settings_voice_library),
    VOICE_ADVANCED(VOICE, R.string.settings_voice_advanced),

    LAYERS(
        MAP, R.string.set_layers,
        R.string.settings_transit_layer, R.string.settings_transit_lines_metro, R.string.settings_transit_lines_trains,
        R.string.settings_bike_share_layer, R.string.settings_topography,
    ),
    BUILDINGS(
        MAP, R.string.set_buildings,
        R.string.settings_buildings_3d, R.string.settings_building_overlay, R.string.settings_house_numbers,
    ),
    COLORS(MAP, R.string.set_colors, R.string.settings_map_look, R.string.settings_map_colors),
    NAMES(MAP, R.string.settings_map_names),
    MOVES(
        MAP, R.string.set_moves,
        R.string.settings_keep_north_up, R.string.settings_turn_with_travel, R.string.settings_two_finger_tilt, R.string.settings_smooth_zoom,
    ),
    OPENS(MAP, R.string.settings_start_view, R.string.settings_start_view_drive),
    PARKING(MAP, R.string.set_parking, R.string.settings_parking_button, R.string.settings_auto_parking, R.string.settings_auto_parking_bt),
    BUTTONS(MAP, R.string.set_buttons, R.string.settings_layers_button, R.string.settings_category_chips, R.string.settings_map_buttons),

    PLACE_PAGES(
        SEARCH, R.string.set_place_pages,
        R.string.settings_place_pages, R.string.settings_show_reviews, R.string.settings_reviews_on_tap, R.string.settings_read_all_reviews,
        R.string.settings_load_photos, R.string.settings_photos_on_tap, R.string.settings_details_retry, R.string.settings_hide_adult,
        R.string.settings_hide_external_links,
    ),
    ON_MAP(
        SEARCH, R.string.settings_map_places,
        R.string.settings_places_source, R.string.settings_places_source_open, R.string.settings_places_source_google,
        R.string.settings_places_source_both, R.string.settings_show_pois, R.string.settings_places_lookup, R.string.settings_pin_lookup,
        R.string.settings_show_civic, R.string.settings_show_transit_stops, R.string.settings_transit_stops_bus, R.string.settings_transit_stops_metro,
        R.string.settings_transit_stops_train, R.string.settings_poi_icon_size, R.string.settings_place_names,
    ),
    RESULTS(
        SEARCH, R.string.set_results,
        R.string.settings_contacts_search, R.string.settings_other_locations_auto, R.string.settings_open_now_default, R.string.settings_open_soon,
        R.string.settings_result_tap_zoom, R.string.settings_quick_chips,
    ),
    SPEAK(
        SEARCH, R.string.set_speak,
        R.string.settings_voice_search_toggle, R.string.settings_asr_engines_title, R.string.settings_voice_search_engine_title,
        R.string.voice_capture_examples_title,
    ),

    LIGHT(
        APPEARANCE, R.string.set_light,
        R.string.settings_follow_system, R.string.settings_theme_light, R.string.settings_theme_dark, R.string.settings_theme_amoled,
        R.string.settings_theme_auto, R.string.settings_dynamic_color, R.string.settings_theme_amoled_for_dark, R.string.settings_nav_day_night,
    ),
    LETTERS(APPEARANCE, R.string.set_letters, R.string.settings_font, R.string.settings_ui_scale),
    LANGUAGE(APPEARANCE, R.string.settings_language, R.string.settings_follow_system_language, R.string.settings_directions_language, R.string.settings_directions_same_as_app),
    UNITS(
        APPEARANCE, R.string.set_units_clock,
        R.string.settings_units, R.string.settings_units_imperial, R.string.settings_units_metric, R.string.settings_clock,
    ),

    GOOGLE_USES(PRIVACY, R.string.set_asks, R.string.settings_google_uses, R.string.settings_google_uses_traffic, R.string.settings_route_traffic_on_tap),
    GOOGLE_ASKED(PRIVACY, R.string.set_asked, R.string.settings_google_usage),
    GOOGLE_SESSION(PRIVACY, R.string.settings_google_session, R.string.settings_block_google_telemetry),
    GOOGLE_LINKS(PRIVACY, R.string.settings_maps_links),
    HISTORY(PRIVACY, R.string.settings_clear_history);

    companion object {
        /** The line of [page] that holds the setting called [label], or is called that itself. */
        fun holding(context: Context, page: SettingsSection, label: String?): SettingsFold? = label?.let {
            entries.firstOrNull { f -> f.page == page && (f.labels.toList() + f.title).any { id -> context.getString(id).equals(label, ignoreCase = true) } }
        }
    }
}
