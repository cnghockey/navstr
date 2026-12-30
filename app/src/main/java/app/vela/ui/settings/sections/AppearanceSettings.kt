package app.vela.ui.settings.sections

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.ui.*
import app.vela.ui.icons.SymOutlined
import app.vela.ui.settings.*
import app.vela.ui.theme.AppTheme
import app.vela.ui.theme.DynamicColor
import app.vela.ui.theme.ThemeMode
import app.vela.ui.theme.amoledDarkMatters
import app.vela.ui.theme.navDayNightMatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings > Look and language: light and dark, the letters, the language, units and the clock. The
 *  map's own colors are on the Map page. */
@Composable
internal fun AppearanceSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    SettingsScaffold(stringResource(R.string.settings_appearance), onBack) { topRow ->
        SettingsGroup {
            // The top focusable row: Back routes its DOWN here, UP from here goes back to Back.
            FoldRow(SettingsFold.LIGHT, SymOutlined.Contrast, lightLine(), topRow) { LightRows() }
            GroupDivider()
            FoldRow(SettingsFold.LETTERS, SymOutlined.TextFields, lettersLine()) { LetterRows() }
        }
        SettingsGroup {
            FoldRow(SettingsFold.LANGUAGE, SymOutlined.Translate, languageLine()) { LanguageRows() }
            GroupDivider()
            FoldRow(SettingsFold.UNITS, SymOutlined.Straighten, unitsLine()) {
                SelectableRow(stringResource(R.string.settings_units_imperial), Units.imperial.value, { Units.set(context, true) })
                SelectableRow(stringResource(R.string.settings_units_metric), !Units.imperial.value, { Units.set(context, false) })
                // The device setting unless picked here (discussion #637). Transit times already on
                // screen keep their format until the next fetch.
                ChoiceRows(
                    R.string.settings_clock,
                    listOf("system" to R.string.settings_clock_system, "12" to R.string.settings_clock_12, "24" to R.string.settings_clock_24),
                    Clock24.mode.value,
                ) { Clock24.set(context, it) }
            }
        }
        SettingsGroup {
            ToggleRow(
                label = stringResource(R.string.settings_page_transitions),
                checked = PageTransitions.enabled.value,
                onCheckedChange = { PageTransitions.set(context, it) },
                hint = stringResource(R.string.settings_page_transitions_hint),
            )
            GroupDivider()
            // The component's state IS what is kept (it survives reboots and updates); mirrored here
            // so the switch moves without a restart.
            var generic by remember { mutableStateOf(AppNameAlias.isGeneric(context)) }
            ToggleRow(
                label = stringResource(R.string.settings_app_name_generic),
                checked = generic,
                onCheckedChange = { generic = it; AppNameAlias.setGeneric(context, it) },
                hint = stringResource(R.string.settings_app_name_generic_hint),
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun LightRows() {
    val context = LocalContext.current
    listOf(
        ThemeMode.SYSTEM to R.string.settings_follow_system,
        ThemeMode.LIGHT to R.string.settings_theme_light,
        ThemeMode.DARK to R.string.settings_theme_dark,
        ThemeMode.AMOLED to R.string.settings_theme_amoled,
        // By the actual sun, not by the clock and not by the phone (issue #262). A mode, not a
        // switch: picking it replaces whatever light or dark was there.
        ThemeMode.AUTO to R.string.settings_theme_auto,
    ).forEach { (mode, label) -> SelectableRow(stringResource(label), AppTheme.mode.value == mode, { AppTheme.set(context, mode) }) }
    Hint(stringResource(R.string.settings_theme_auto_hint))
    // The wallpaper's colors on the app's buttons and cards (issue #15). Android 12 and up only:
    // below that there is no such palette, so the row is not shown at all.
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) ToggleRow(
        label = stringResource(R.string.settings_dynamic_color),
        checked = DynamicColor.on.value,
        onCheckedChange = { DynamicColor.set(context, it) },
        hint = stringResource(R.string.settings_dynamic_color_hint),
    )
    // Black for the dark that comes by itself, the app's and the map's. Hidden where nothing turns
    // dark by itself, and on AMOLED, which is black every time.
    if (amoledDarkMatters(AppTheme.mode.value, AppTheme.mapMode.value, AppTheme.navDayNight.value)) ToggleRow(
        label = stringResource(R.string.settings_theme_amoled_for_dark),
        checked = AppTheme.amoledDark.value,
        onCheckedChange = { AppTheme.setAmoledDark(context, it) },
        hint = stringResource(R.string.settings_theme_amoled_for_dark_hint),
    )
    // Keep the app dark, but drive by a light map in daylight. Hidden where that already happens
    // (the app on AUTO with the map following it or on AUTO too).
    if (navDayNightMatters(AppTheme.mode.value, AppTheme.mapMode.value)) ToggleRow(
        label = stringResource(R.string.settings_nav_day_night),
        checked = AppTheme.navDayNight.value,
        onCheckedChange = { AppTheme.setNavDayNight(context, it) },
        hint = stringResource(R.string.settings_nav_day_night_hint),
    )
}

/** The font (issue #252): the ones that come with the app, the phone's, or a file the user has. */
@Composable
private fun LetterRows() {
    val context = LocalContext.current
    val bad = stringResource(R.string.settings_font_bad)
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            // Off the main thread: the copy is up to 12 MB and a cloud documents provider
            // downloads the file synchronously inside openInputStream (an ANR on Drive).
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    AppFont.setCustom(context, uri, queryDisplayName(context, uri) ?: context.getString(R.string.settings_font_custom))
                }
                if (!ok) android.widget.Toast.makeText(context, bad, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    RowTitle(stringResource(R.string.settings_font))
    // A font's own name is not translated.
    listOf(
        AppFont.Choice.FIGTREE to "Figtree",
        AppFont.Choice.FLEX to "Google Sans Flex",
        AppFont.Choice.VAZIRMATN to "Vazirmatn",
        AppFont.Choice.SYSTEM to stringResource(R.string.settings_font_system),
    ).forEach { (font, label) -> SelectableRow(label, AppFont.choice.value == font, { AppFont.set(context, font) }) }
    // Every file is offered: fonts arrive under a pile of types (font/ttf, application/x-font-ttf,
    // application/octet-stream from some file managers), and AppFont turns down what will not load.
    SelectableRow(
        label = AppFont.customName.value ?: stringResource(R.string.settings_font_choose),
        selected = AppFont.choice.value == AppFont.Choice.CUSTOM,
        onClick = { picker.launch(arrayOf("*/*")) },
    )
    Hint(stringResource(R.string.set_font_figtree_hint))
    // Every control and sheet, not the map: for car and tablet screens where buttons run small.
    ChipChoices(
        title = stringResource(R.string.settings_ui_scale),
        choices = listOf(0.9f, 1.0f, 1.15f, 1.3f).map { it to "${Math.round(it * 100)}%" },
        selected = { kotlin.math.abs(UiScale.factor.value - it) < 0.01f },
    ) { UiScale.set(context, it) }
}

/** The app's language, and the directions' (issue 701): each a switch in the common case, and the
 *  list only when it is off. */
@Composable
private fun LanguageRows() {
    val context = LocalContext.current
    val asPhone = AppLocale.language.value.isBlank()
    ToggleRow(
        label = stringResource(R.string.settings_follow_system_language),
        checked = asPhone,
        // Off starts on the language closest to the phone's, so the list opens on a real choice.
        onCheckedChange = { on -> AppLocale.set(context, if (on) "" else AppLocale.deviceDefaultSupported()) },
        hint = stringResource(R.string.settings_language_hint),
    )
    if (!asPhone) AppLocale.SUPPORTED.forEach { code ->
        SelectableRow(AppLocale.endonym(code), AppLocale.language.value == code, { AppLocale.set(context, code) })
    }
    RowTitle(stringResource(R.string.settings_directions_language))
    val asApp = AppLocale.directions.value.isBlank()
    ToggleRow(
        label = stringResource(R.string.settings_directions_same_as_app),
        checked = asApp,
        onCheckedChange = { on -> AppLocale.setDirections(context, if (on) "" else AppLocale.language.value.ifBlank { AppLocale.deviceDefaultSupported() }) },
        hint = stringResource(R.string.settings_directions_language_hint),
    )
    if (!asApp) AppLocale.SUPPORTED.forEach { code ->
        SelectableRow(AppLocale.endonym(code), AppLocale.directions.value == code, { AppLocale.setDirections(context, code) })
    }
}

/** The human file name behind a document [uri], for the settings row. */
private fun queryDisplayName(context: android.content.Context, uri: android.net.Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
}.getOrNull()
