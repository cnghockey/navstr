package app.vela.ui.settings.sections

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.vela.BuildConfig
import app.vela.R
import app.vela.ui.DpadRingBox // D-pad-only operation (docs/dpad.md)
import app.vela.ui.WhatsNew
import app.vela.ui.dpadHighlight
import app.vela.ui.dpadRowSibling
import app.vela.ui.icons.SymOutlined
import app.vela.ui.map.MapUiState
import app.vela.ui.map.MapViewModel
import app.vela.ui.settings.GroupDivider
import app.vela.ui.settings.Hint
import app.vela.ui.settings.SettingRow
import app.vela.ui.settings.SettingsGroup
import app.vela.ui.settings.SettingsScaffold
import app.vela.ui.settings.ToggleRow
import app.vela.ui.settings.settingsAnchor
import app.vela.update.InstallSource

/** Settings > Update: which version this is and the way to a newer one, what is new in it, and how
 *  updates come. */
@Composable
internal fun UpdateSettingsScreen(vm: MapViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("vela_settings", Context.MODE_PRIVATE) }
    SettingsScaffold(stringResource(R.string.set_update), onBack) { topRow ->
        SettingsGroup {
            // A tap copies it: a bug report needs the exact version (issue #58). The top focusable
            // row: Back routes its DOWN here, UP from here goes back to Back.
            CopyLine(
                stringResource(R.string.settings_version_line, BuildConfig.VERSION_NAME, app.vela.update.buildNumber(BuildConfig.VERSION_CODE)),
                stringResource(R.string.settings_version_copied),
                topRow.settingsAnchor(stringResource(R.string.settings_version)),
            )
            NewerVersion(vm, state)
        }
        SettingsGroup {
            // The notes of this build, on demand (they also show once after an update).
            SettingRow(SymOutlined.NewReleases, stringResource(R.string.settings_whatsnew), stringResource(R.string.settings_whatsnew_hint)) {
                WhatsNew.show(context, force = true)
            }
            GroupDivider()
            ToggleRow(
                label = stringResource(R.string.whatsnew_show_after_updates),
                checked = WhatsNew.enabled.value,
                onCheckedChange = { WhatsNew.setEnabled(context, it) },
            )
            GroupDivider()
            // A check when the app starts, about once a day. The phone's own installer does the
            // install either way.
            var selfUpdate by remember { mutableStateOf(prefs.getBoolean("self_update_check", true)) }
            ToggleRow(
                label = stringResource(R.string.settings_update_auto),
                checked = selfUpdate,
                onCheckedChange = { selfUpdate = it; prefs.edit().putBoolean("self_update_check", it).apply() },
                hint = stringResource(R.string.settings_update_auto_hint),
            )
        }
        SettingsGroup {
            KeepUpdatingRow()
            GroupDivider()
            Hint(installerLine())
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** The newer version with its button, or the button that looks for one. The same state and the same
 *  download as the card on the map, so either place shows what the other started. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewerVersion(vm: MapViewModel, state: MapUiState) {
    var says by remember { mutableStateOf<String?>(null) }
    val checking = stringResource(R.string.settings_update_checking)
    val none = stringResource(R.string.settings_update_none)
    val failed = stringResource(R.string.settings_update_failed)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        val newer = state.updateInfo
        val pct = state.updateDownloadPct
        if (newer == null) {
            DpadRingBox(ButtonDefaults.shape, Modifier.settingsAnchor(stringResource(R.string.settings_update_check_now))) {
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        says = checking
                        vm.checkForUpdateNow { found -> says = when (found) { true -> null; false -> none; null -> failed } }
                    },
                ) { Text(stringResource(R.string.settings_update_check_now)) }
            }
        } else {
            Text(stringResource(R.string.update_available_title, newer.versionName), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            if (pct != null) {
                Text(stringResource(R.string.update_downloading, pct), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                app.vela.ui.VelaProgressBar(pct / 100f)
                TextButton(onClick = { vm.cancelUpdateDownload() }, modifier = Modifier.dpadHighlight(ButtonDefaults.textShape)) {
                    Text(stringResource(R.string.settings_cancel))
                }
            } else {
                // The ring takes each button's own shape (issue #65).
                val focus = remember { List(2) { FocusRequester() } }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DpadRingBox(ButtonDefaults.shape) {
                        Button(modifier = Modifier.dpadRowSibling(focus, 0), onClick = { vm.downloadUpdate() }) { Text(stringResource(R.string.update_install)) }
                    }
                    DpadRingBox(ButtonDefaults.textShape) {
                        TextButton(modifier = Modifier.dpadRowSibling(focus, 1), onClick = { vm.dismissUpdate(); says = null }) { Text(stringResource(R.string.update_later)) }
                    }
                }
            }
        }
    }
    says?.let { Hint(it) }
}

/** Who Android says installed this build. Android Auto only lists a navigation app whose install
 *  source is Play, which King Installer and AAEnabler set on purpose and a self-update can reset:
 *  this line says whether that is still so, before an update and after one. Who STARTED the install
 *  is its own record, and the one newer Android Auto reads: said when it is another. */
@Composable
private fun installerLine(): String {
    val context = LocalContext.current
    val installer = remember { InstallSource.installingPackage(context) }
    val initiator = remember { InstallSource.initiatingPackage(context) }
    val line = when {
        InstallSource.setForCar(context) -> stringResource(R.string.settings_installer_play, installer ?: initiator ?: "")
        installer.isNullOrBlank() -> stringResource(R.string.settings_installer_none)
        else -> stringResource(R.string.settings_installer_other, installer)
    }
    return if (initiator.isNullOrBlank() || initiator == installer) line else line + " " + stringResource(R.string.settings_installer_started_by, initiator)
}

/**
 * "Keep Vela updating" (SPEC 15, Keep Vela updating): the row opens the guide, and the button opens
 * Developer options, where Android keeps the switch that lets apps from unregistered developers
 * install and update. No intent opens that switch. While Developer options is off the button opens
 * the device info page instead and says to tap Build number. Shown on every phone; on one that
 * will not check ([app.vela.update.KeepUpdating.neverChecks]) it is grayed, says there is nothing
 * to do, and has no button.
 */
@Composable
private fun KeepUpdatingRow() {
    val context = LocalContext.current
    val label = stringResource(R.string.keep_updating_title)
    val buildNumber = stringResource(R.string.settings_keep_updating_build_number)
    // Package manager calls, so off the main thread. Null until read: the row shows its title only.
    // The adb dial keepUpdatingShow shows it as on a phone that checks.
    val checks by androidx.compose.runtime.produceState<Boolean?>(null) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            app.vela.update.KeepUpdating.forced() != 0 || !app.vela.update.KeepUpdating.readNeverChecks(context)
        }
    }
    if (checks == false) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            modifier = Modifier
                .fillMaxWidth()
                .settingsAnchor(label)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        )
        Hint(stringResource(R.string.settings_keep_updating_not_needed))
        Spacer(Modifier.height(10.dp))
        return
    }
    var devOn by remember { mutableStateOf(app.vela.update.KeepUpdating.developerOptionsOn(context)) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) devOn = app.vela.update.KeepUpdating.developerOptionsOn(context)
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    Text(
        label,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier
            .fillMaxWidth()
            .settingsAnchor(label)
            .dpadHighlight()
            .clickable { app.vela.update.KeepUpdating.openGuide(context) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    )
    if (checks == null) return
    Hint(stringResource(R.string.settings_keep_updating_hint))
    if (!devOn) Hint(buildNumber)
    Spacer(Modifier.height(4.dp))
    DpadRingBox(androidx.compose.material3.ButtonDefaults.filledTonalShape, Modifier.padding(horizontal = 16.dp)) {
        FilledTonalButton(
            onClick = {
                if (!app.vela.update.KeepUpdating.openDeveloperOptions(context)) {
                    android.widget.Toast.makeText(context, buildNumber, android.widget.Toast.LENGTH_LONG).show()
                }
            },
        ) {
            Text(stringResource(if (devOn) R.string.settings_keep_updating_dev_options else R.string.settings_keep_updating_dev_off))
        }
    }
    Spacer(Modifier.height(10.dp))
}
