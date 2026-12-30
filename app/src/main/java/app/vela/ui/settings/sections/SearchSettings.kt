package app.vela.ui.settings.sections

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.vela.R
import app.vela.ui.*
import app.vela.ui.icons.SymOutlined
import app.vela.ui.map.MapUiState
import app.vela.ui.map.MapViewModel
import app.vela.ui.settings.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.shape.RoundedCornerShape as DpadShape

/** Settings > Search and places: what a place's page shows, the places the map draws, what a search
 *  finds, and the search by voice. */
@Composable
internal fun SearchSettingsScreen(vm: MapViewModel, onBack: () -> Unit, onOpenQuickChips: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.refreshAsr() }
    SettingsScaffold(stringResource(R.string.settings_search), onBack) { topRow ->
        SettingsGroup {
            // The top focusable control: Back routes its DOWN here, UP from here goes back to Back.
            FoldRow(SettingsFold.PLACE_PAGES, SymOutlined.PhotoLibrary, placesLine(), topRow) {
                ReviewAndPhotoRows()
                ToggleRow(
                    label = stringResource(R.string.settings_hide_adult),
                    checked = HideAdult.on.value,
                    onCheckedChange = { HideAdult.set(context, it) },
                    hint = stringResource(R.string.settings_hide_adult_hint),
                )
                ToggleRow(
                    label = stringResource(R.string.settings_hide_external_links),
                    checked = HideExternalLinks.on.value,
                    onCheckedChange = { HideExternalLinks.set(context, it) },
                    hint = stringResource(R.string.settings_hide_external_links_hint),
                )
            }
            GroupDivider()
            FoldRow(SettingsFold.ON_MAP, SymOutlined.Storefront, placesOnMapLine()) {
                PlacesSourceRows()
                PlacesOnMapRows()
            }
        }
        SettingsGroup {
            FoldRow(SettingsFold.RESULTS, SymOutlined.ManageSearch, resultsLine()) { ResultRows(onOpenQuickChips) }
            GroupDivider()
            FoldRow(SettingsFold.SPEAK, SymOutlined.Mic, speakLine(state)) {
                ToggleRow(
                    label = stringResource(R.string.settings_voice_search_toggle),
                    checked = VoiceSearch.enabled.value,
                    onCheckedChange = { VoiceSearch.set(context, it) },
                    hint = stringResource(R.string.settings_voice_search_hint),
                )
                AsrEngineRows(vm, state)
                VoiceProviderRows(state)
                VoiceCommandRows()
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ResultRows(onOpenQuickChips: () -> Unit) {
    val context = LocalContext.current
    // Contacts-in-search (issue #243): READ_CONTACTS is asked HERE, at the point of use -
    // flipping the toggle on - never at install/onboarding. A denial leaves it off.
    val scope = rememberCoroutineScope()
    fun turnOn() {
        ContactsSearch.set(context, true)
        scope.launch(Dispatchers.IO) { app.vela.data.ContactAddresses.reload(context) }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) turnOn() }
    ToggleRow(
        label = stringResource(R.string.settings_contacts_search),
        checked = ContactsSearch.enabled.value,
        onCheckedChange = { on ->
            when {
                !on -> ContactsSearch.set(context, false)
                app.vela.data.ContactAddresses.hasPermission(context) -> turnOn()
                else -> ask.launch(android.Manifest.permission.READ_CONTACTS)
            }
        },
        hint = stringResource(R.string.settings_contacts_search_hint),
    )
    OtherLocationsRow()
    // Kinds of places start with the results list's Open now chip on (issue #1027).
    ToggleRow(
        label = stringResource(R.string.settings_open_now_default),
        checked = OpenNowDefault.on.value,
        onCheckedChange = { OpenNowDefault.set(context, it) },
        hint = stringResource(R.string.settings_open_now_default_hint),
    )
    // The Open now filter also keeps a place that opens within the window (#1027).
    if (OpenNowDefault.soonOffered()) {
        val soonMin = OpenNowDefault.windowMinutes()
        ToggleRow(
            label = stringResource(R.string.settings_open_soon),
            checked = OpenNowDefault.soon.value,
            onCheckedChange = { OpenNowDefault.setSoon(context, it) },
            hint = androidx.compose.ui.res.pluralStringResource(R.plurals.settings_open_soon_hint, soonMin, soonMin),
        )
    }
    ToggleRow(
        label = stringResource(R.string.settings_result_tap_zoom),
        checked = ResultTapZoom.on.value,
        onCheckedChange = { ResultTapZoom.set(context, it) },
        hint = stringResource(R.string.settings_result_tap_zoom_hint),
    )
    QuickChipsRow(onOpenQuickChips)
}

/**
 * The speech engines that run on the phone (upstream 5d2a6636 + 137beea9): Whisper (many languages,
 * smallest, the default) plus opt-in SenseVoice and Moonshine. Download one or more, pick which the
 * mic uses, remove to free space. D-pad safety: every control is a FULL-WIDTH single focus stop - an
 * installed engine renders its own row AND a SEPARATE "Remove" row (never two nested targets in one
 * row), a not-installed engine a "Download" row. One download at a time (the collision guard).
 */
@Composable
private fun AsrEngineRows(vm: MapViewModel, state: MapUiState) {
    RowTitle(stringResource(R.string.settings_asr_engines_title))
    Hint(stringResource(R.string.settings_asr_engines_hint))
    val anyAsrBusy = state.asrDownloadingId != null
    app.vela.voice.AsrEngine.entries.forEach { engine ->
        val installed = engine.id in state.asrInstalledIds
        val active = engine.id == state.asrActiveId && installed
        val thisDownloading = state.asrDownloadingId == engine.id
        val langs = stringResource(
            when (engine) {
                app.vela.voice.AsrEngine.WHISPER_TINY, app.vela.voice.AsrEngine.WHISPER_BASE, app.vela.voice.AsrEngine.WHISPER_SMALL -> R.string.settings_asr_langs_whisper
                app.vela.voice.AsrEngine.SENSE_VOICE -> R.string.settings_asr_langs_sensevoice
                app.vela.voice.AsrEngine.MOONSHINE -> R.string.settings_asr_langs_moonshine
            },
        )
        val meta = stringResource(R.string.settings_asr_engine_meta, langs, engine.sizeMb)
        // D-pad: a keeper PER ENGINE ROW (same idiom as the routing-region rows) so when this
        // engine's control swaps Download -> spinner -> Use/Remove, the highlight stays on it
        // instead of teleporting to the top of the page. DpadFocusHandoff inside each branch,
        // dpadFocusKept on every variant, one retarget per row (docs/dpad.md; AGENTS.md).
        val keeper = rememberDpadFocusKeeper()
        when {
            thisDownloading -> {
                val pct = state.asrDownloadPct ?: 0f
                val queued = state.asrDownloadPct == null
                DpadFocusHandoff(keeper)
                Column(Modifier.fillMaxWidth().dpadFocusKept(keeper).dpadHighlight(DpadShape(6.dp)).focusable().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(engine.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                    Text(
                        when {
                            queued -> stringResource(R.string.map_asr_waiting)
                            state.asrInstalling -> stringResource(R.string.settings_voice_search_installing)
                            else -> stringResource(R.string.settings_voice_search_downloading, (pct * 100).toInt())
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(6.dp))
                    // Indeterminate while queued/installing (nothing to count): a frozen bar reads as stuck.
                    app.vela.ui.VelaProgressBar(if (queued || state.asrInstalling) null else pct)
                    // No cancel during the unpack - the bytes are already down.
                    if (!state.asrInstalling) {
                        androidx.compose.material3.TextButton(
                            onClick = { vm.cancelAsrDownload() },
                            modifier = Modifier.dpadHighlight(androidx.compose.foundation.shape.CircleShape),
                        ) { Text(stringResource(R.string.settings_cancel)) }
                    }
                }
            }
            installed -> {
                // ONE focus stop = the whole row (dpadClickable), like a SelectableRow.
                // OK selects this engine; the ring is the only focus signal (dpadClickable drops
                // Material's gray layer under key input).
                DpadFocusHandoff(keeper)
                Row(
                    Modifier.fillMaxWidth().dpadHighlight(DpadShape(6.dp)).dpadClickable(enabled = !active) { vm.selectAsrEngine(engine) }
                        .semantics { selected = active; role = Role.RadioButton }.dpadFocusKept(keeper).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(engine.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                        Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    ChoiceMark(active)
                }
                // Remove is a SEPARATE full-width row (its own single focus stop), never a nested
                // target inside the row above - the anti-pattern the audits reject.
                Row(
                    Modifier.fillMaxWidth().dpadHighlight(DpadShape(6.dp)).dpadClickable { vm.deleteAsrEngine(engine) }.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.settings_voice_search_remove), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
            else -> {
                DpadFocusHandoff(keeper)
                Row(
                    Modifier.fillMaxWidth().dpadHighlight(DpadShape(6.dp)).dpadClickable(enabled = !anyAsrBusy) { vm.downloadAsrEngine(engine) }.dpadFocusKept(keeper).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(engine.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                        Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(stringResource(R.string.settings_voice_search_download, engine.sizeMb), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        LaunchedEffect(thisDownloading, installed, active) { keeper.retarget() }
        Spacer(Modifier.height(4.dp))
    }
}

/**
 * Which one the mic asks, shown only when there is a choice (the phone's own model AND a voice app, or
 * two voice apps): the app's own first with the provider as its fallback, Android's default, or one app
 * by name so that Android never puts its own chooser in between.
 */
@Composable
private fun VoiceProviderRows(state: MapUiState) {
    val context = LocalContext.current
    // Off the main thread: a binder query and a label load per app, like the TTS engine list.
    val providers by produceState(emptyList<VoiceSearch.Provider>()) { value = withContext(Dispatchers.IO) { VoiceSearch.providers(context) } }
    val own = state.asrInstalledIds.isNotEmpty()
    if (!(own && providers.isNotEmpty()) && providers.size <= 1) return
    RowTitle(stringResource(R.string.settings_voice_search_engine_title))
    val system = VoiceSearch.engine.value == VoiceSearch.Engine.SYSTEM
    val picked = providers.firstOrNull { it.component.flattenToString() == VoiceSearch.provider.value }
    if (own) SelectableRow(stringResource(R.string.settings_voice_search_engine_auto), !system, { VoiceSearch.setEngine(context, VoiceSearch.Engine.AUTO) })
    SelectableRow(stringResource(R.string.settings_voice_search_engine_default), system && picked == null, {
        VoiceSearch.clearProvider(context)
        VoiceSearch.setEngine(context, VoiceSearch.Engine.SYSTEM)
    })
    providers.forEach { p ->
        SelectableRow(p.label, system && picked == p, {
            VoiceSearch.setProvider(context, p.component)
            VoiceSearch.setEngine(context, VoiceSearch.Engine.SYSTEM)
        })
    }
}

/** What the mic and the search bar understand as commands (discussion #365), in the app language,
 *  straight from the phrase list the parser is tested against. */
@Composable
private fun VoiceCommandRows() {
    val examples = remember { app.vela.core.search.VoiceCommandExamples.forLanguage(app.vela.ui.AppLocale.effective().language) }
    RowTitle(stringResource(R.string.voice_capture_examples_title))
    examples.map { it.kind }.distinct().forEach { kind ->
        Column(Modifier.fillMaxWidth().dpadHighlight(DpadShape(10.dp)).focusable().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(
                stringResource(
                    when (kind) {
                        app.vela.core.search.VoiceCommandExamples.Kind.HOME -> R.string.voice_cmd_home
                        app.vela.core.search.VoiceCommandExamples.Kind.WORK -> R.string.voice_cmd_work
                        app.vela.core.search.VoiceCommandExamples.Kind.GO -> R.string.voice_cmd_go
                        app.vela.core.search.VoiceCommandExamples.Kind.ROUTE -> R.string.voice_cmd_route
                        app.vela.core.search.VoiceCommandExamples.Kind.NEARBY -> R.string.voice_cmd_nearby
                        app.vela.core.search.VoiceCommandExamples.Kind.ETA -> R.string.voice_cmd_eta
                    },
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            examples.filter { it.kind == kind }.forEach { e ->
                Text(
                    "\u201C${e.phrase}\u201D",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    Hint(stringResource(R.string.voice_cmd_hint))
}
