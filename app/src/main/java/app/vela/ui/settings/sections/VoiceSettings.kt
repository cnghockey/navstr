package app.vela.ui.settings.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.vela.R
import app.vela.core.voice.VoiceEngine
import app.vela.ui.map.MapUiState
import app.vela.ui.map.MapViewModel
import app.vela.ui.settings.ChipChoices
import app.vela.ui.settings.FoldRow
import app.vela.ui.settings.GroupDivider
import app.vela.ui.settings.Hint
import app.vela.ui.settings.SelectableRow
import app.vela.ui.settings.SettingsFold
import app.vela.ui.settings.SettingsGroup
import app.vela.ui.settings.SettingsScaffold
import app.vela.ui.settings.ToggleRow
import app.vela.ui.settings.RowTitle
import app.vela.ui.settings.voiceSaysLine
import app.vela.ui.icons.SymOutlined
import app.vela.ui.dpadFieldEscape // D-pad-only operation (docs/dpad.md)
import app.vela.ui.dpadHighlight
import app.vela.ui.dpadRowSibling
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Settings > Voice: on, alerts only or off, then what it says, which voice, the voices to download,
 *  and the finer choices. */
@Composable
internal fun VoiceSettingsScreen(vm: MapViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Enumerated OFF the main thread: queryIntentServices and a label per engine took over 5 s on a
    // flip phone and froze the page. Cached in VoiceGuide; null until read.
    val engines by produceState<List<VoiceEngine>?>(null, state.voiceDownloadingId) {
        value = withContext(Dispatchers.IO) { vm.voiceEngines() }
    }
    SettingsScaffold(stringResource(R.string.settings_voice), onBack) { topRow ->
        // The master choice: persisted, and the in-nav speaker button steps the SAME state (issue
        // 735): on, alerts only (muted, with the speeding and camera alerts as a chime), off.
        SettingsGroup {
            RowTitle(stringResource(R.string.settings_spoken_directions))
            listOf(
                Triple(false, false, R.string.settings_voice_mode_on),
                Triple(true, true, R.string.settings_voice_mode_alerts),
                Triple(true, false, R.string.settings_voice_mode_off),
            ).forEachIndexed { i, (muted, alerts, label) ->
                SelectableRow(
                    label = stringResource(label),
                    selected = state.voiceMuted == muted && state.voiceAlertsOnly == alerts,
                    onClick = { vm.setVoiceMode(muted = muted, alertsOnly = alerts) },
                    // The top focusable control: Back routes its DOWN here, UP from here goes back to Back.
                    modifier = if (i == 0) topRow else Modifier,
                )
            }
            Hint(stringResource(R.string.settings_voice_mode_hint))
        }
        VoiceDownload(vm, state)
        SettingsGroup {
            // Nothing is said while the voice is off, so there is nothing to choose.
            if (!state.voiceMuted) {
                FoldRow(SettingsFold.VOICE_SAYS, SymOutlined.FormatQuote, voiceSaysLine()) {
                    ToggleRow(
                        label = stringResource(R.string.settings_spoken_road_names),
                        checked = app.vela.ui.SpokenRoadNames.on.value,
                        onCheckedChange = { app.vela.ui.SpokenRoadNames.set(context, it) },
                        hint = stringResource(R.string.settings_spoken_road_names_hint),
                    )
                    // How much is said (issue #718): the step between everything and the switch above.
                    app.vela.ui.settings.ChoiceRows(
                        R.string.settings_spoken_detail,
                        listOf(
                            app.vela.core.nav.SpokenDetail.Mode.FULL to R.string.settings_spoken_detail_full,
                            app.vela.core.nav.SpokenDetail.Mode.BRIEF to R.string.settings_spoken_detail_brief,
                            app.vela.core.nav.SpokenDetail.Mode.EXITS to R.string.settings_spoken_detail_exits,
                        ),
                        app.vela.ui.SpokenDetail.mode.value,
                    ) { app.vela.ui.SpokenDetail.set(context, it) }
                    Hint(stringResource(R.string.settings_spoken_detail_hint))
                }
                GroupDivider()
            }
            FoldRow(SettingsFold.VOICE_WHICH, SymOutlined.VolumeUp, state.selectedEngine?.label) { WhichVoiceRows(vm, state, engines) }
            GroupDivider()
            FoldRow(SettingsFold.VOICE_LIBRARY, SymOutlined.CloudDownload, null) { VoiceLibrary(vm, state) }
            if (engines?.isNotEmpty() == true) {
                GroupDivider()
                FoldRow(SettingsFold.VOICE_ADVANCED, SymOutlined.Tune, null) { FinerVoiceRows(vm, state) }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** A voice on its way, in sight while the library is closed; or, while the app's own voice is not on
 *  the phone, one button for it (user 2026-07-20). */
@Composable
private fun VoiceDownload(vm: MapViewModel, state: MapUiState) {
    state.voiceDownloadingId?.let { id ->
        val name = vm.voiceCatalog().firstOrNull { it.id == id }?.displayName ?: stringResource(R.string.settings_voice_fallback_name)
        val pct = state.voiceDownloadPct ?: 0f
        SettingsGroup {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                // The bytes are down and the archive is unpacked (~15 s): its own words and an open
                // bar, or it reads as a download stuck at 100%.
                Text(
                    if (state.voiceInstalling) stringResource(R.string.settings_voice_search_installing)
                    else stringResource(R.string.settings_voice_downloading, name, (pct * 100).toInt()),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.height(6.dp))
                app.vela.ui.VelaProgressBar(if (state.voiceInstalling) null else pct)
                if (!state.voiceInstalling) TextButton(onClick = { vm.cancelVoiceDownload() }, modifier = Modifier.dpadHighlight(CircleShape)) {
                    Text(stringResource(R.string.settings_cancel))
                }
            }
        }
        return
    }
    val own = vm.voiceCatalog().firstOrNull { it.id == vm.defaultVoiceId() }?.takeIf { it.id !in state.installedVoiceIds } ?: return
    SettingsGroup {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Button(onClick = { vm.downloadVoice(own.id) }, modifier = Modifier.fillMaxWidth().dpadHighlight(CircleShape)) {
                Text(stringResource(R.string.settings_voice_install_vela, own.sizeMb))
            }
        }
        Hint(stringResource(R.string.settings_voice_install_vela_hint))
    }
}

/** The voices on the phone, a test of the one that is picked, and how loud it is. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhichVoiceRows(vm: MapViewModel, state: MapUiState, engines: List<VoiceEngine>?) {
    val context = LocalContext.current
    if (engines == null) return // not read yet
    if (engines.isEmpty()) {
        Hint(stringResource(R.string.settings_voice_none_hint))
        return
    }
    engines.forEach { e -> SelectableRow(e.label, state.selectedEngine?.packageName == e.packageName, { vm.setVoiceEngine(e) }) }
    // FlowRow, not Row: a long translated label moves to the next line instead of wrapping inside
    // its button.
    FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val focus = remember { List(2) { FocusRequester() } } // D-pad L/R across the pair (issue #24)
        FilledTonalButton(modifier = Modifier.dpadHighlight(CircleShape).dpadRowSibling(focus, 0), onClick = { vm.testVoice() }) {
            Text(stringResource(R.string.settings_voice_test), maxLines = 1)
        }
        FilledTonalButton(
            modifier = Modifier.dpadHighlight(CircleShape).dpadRowSibling(focus, 1),
            onClick = {
                runCatching {
                    context.startActivity(
                        android.content.Intent("com.android.settings.TTS_SETTINGS").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            },
        ) { Text(stringResource(R.string.settings_voice_system_settings), maxLines = 1) }
    }
    Hint(stringResource(R.string.settings_voice_test_hint))
    // How loud (issue #245): steps, not a slider, for the useful range is small. The app's own voice
    // scales its audio; a system voice is boosted by a LoudnessEnhancer on its audio session
    // (VoiceGuide, SystemVoiceBoost).
    val prefs = remember { context.getSharedPreferences("vela_settings", android.content.Context.MODE_PRIVATE) }
    var volume by remember { mutableStateOf(prefs.getFloat("voice_volume", 1.0f)) }
    ChipChoices(
        title = stringResource(R.string.settings_voice_volume),
        choices = listOf(
            0.6f to stringResource(R.string.settings_voice_volume_softer),
            1.0f to stringResource(R.string.settings_voice_volume_normal),
            1.6f to stringResource(R.string.settings_voice_volume_louder),
            2.2f to stringResource(R.string.settings_voice_volume_loudest),
        ),
        selected = { volume == it },
        hint = stringResource(R.string.settings_voice_volume_hint),
    ) { volume = it; vm.setVoiceVolume(it) }
}

/** The voice on any text, its speed, and the speaker of a voice that has many. */
@Composable
private fun FinerVoiceRows(vm: MapViewModel, state: MapUiState) {
    androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 16.dp)) {
    // Playground: hear the selected voice on any text (or a nav-style sample).
    Spacer(Modifier.height(8.dp))
    var tryText by remember { mutableStateOf("") }
    OutlinedTextField(
        value = tryText,
        onValueChange = { tryText = it },
        modifier = Modifier.fillMaxWidth().dpadFieldEscape(),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        colors = app.vela.ui.settings.settingsFieldColors(),
        placeholder = { Text(stringResource(R.string.settings_voice_try_label)) },
        maxLines = 3,
    )
    Spacer(Modifier.height(6.dp))
    val navSampleText = stringResource(R.string.settings_voice_nav_sample_text)
    Row(verticalAlignment = Alignment.CenterVertically) {
        // D-pad L/R across the pair (issue #24). See dpadRowSibling.
        val playFocus = remember { List(2) { FocusRequester() } }
        FilledTonalButton(modifier = Modifier.dpadRowSibling(playFocus, 0), onClick = { vm.speakText(tryText) }, enabled = tryText.isNotBlank()) { Text(stringResource(R.string.settings_voice_speak)) }
        Spacer(Modifier.width(8.dp))
        FilledTonalButton(modifier = Modifier.dpadRowSibling(playFocus, 1), onClick = {
            vm.speakText(navSampleText)
        }) { Text(stringResource(R.string.settings_voice_nav_sample)) }
    }
    // Speed applies to whichever voice is selected (neural + system TTS).
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.settings_voice_speed, "%.2fx".format(state.voiceSpeed)),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        val speedFocus = remember { List(2) { FocusRequester() } }  // D-pad L/R across -/+ (issue #24)
        FilledTonalButton(modifier = Modifier.dpadRowSibling(speedFocus, 0), onClick = { vm.setVoiceSpeed(-0.1f) }) { Text("−") }
        Spacer(Modifier.width(6.dp))
        FilledTonalButton(modifier = Modifier.dpadRowSibling(speedFocus, 1), onClick = { vm.setVoiceSpeed(0.1f) }) { Text("+") }
    }
    Hint(stringResource(R.string.settings_voice_speed_hint))
    // Multi-speaker Vela voices (libritts_r=904, VCTK=109, Arctic=18) - let the user audition +
    // pick a variant. Hidden for single-speaker voices (lessac/hfc/…), where it's meaningless.
    if (state.selectedEngine?.packageName?.startsWith("vela.") == true && vm.voiceSpeakerCount() > 1) {
        Spacer(Modifier.height(10.dp))
        val cnt = vm.voiceSpeakerCount()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (cnt > 0) stringResource(R.string.settings_voice_variant_of, state.voiceSpeaker, cnt)
                else stringResource(R.string.settings_voice_variant, state.voiceSpeaker),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            val speakerFocus = remember { List(2) { FocusRequester() } }  // D-pad L/R across left/right steppers (issue #24)
            FilledTonalButton(modifier = Modifier.dpadRowSibling(speakerFocus, 0), onClick = { vm.stepSpeaker(-1) }) { Text("◀") }
            Spacer(Modifier.width(6.dp))
            FilledTonalButton(modifier = Modifier.dpadRowSibling(speakerFocus, 1), onClick = { vm.stepSpeaker(1) }) { Text("▶") }
        }
        Spacer(Modifier.height(8.dp))
        // Jump straight to a variant number (904 is a lot to step through).
        var jump by remember { mutableStateOf("") }
        val goToVariant = {
            jump.trim().toIntOrNull()?.let { vm.setSpeaker(it) }
            jump = ""
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = jump,
                onValueChange = { s -> jump = s.filter { it.isDigit() }.take(4) },
                singleLine = true,
                shape = androidx.compose.foundation.shape.CircleShape,
                colors = app.vela.ui.settings.settingsFieldColors(),
                placeholder = { Text(stringResource(R.string.settings_voice_variant_field)) },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = { goToVariant() }),
                modifier = Modifier.width(150.dp).dpadFieldEscape(),
            )
            Spacer(Modifier.width(8.dp))
            // The old page passed the ring audit here only because an unrelated ringed
            // control sat inside the scan window; the button itself had none.
            FilledTonalButton(
                onClick = goToVariant,
                enabled = jump.isNotBlank(),
                modifier = Modifier.dpadHighlight(androidx.compose.material3.ButtonDefaults.filledTonalShape),
            ) { Text(stringResource(R.string.settings_voice_variant_go)) }
        }
        Hint(stringResource(R.string.settings_voice_variant_hint))
    }
    }
}
