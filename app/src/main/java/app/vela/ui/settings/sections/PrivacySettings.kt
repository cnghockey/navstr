package app.vela.ui.settings.sections

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.net.TorLink
import app.vela.ui.GoogleFree
import app.vela.ui.HideAddress
import app.vela.ui.dpadHighlight // D-pad-only operation (docs/dpad.md)
import app.vela.ui.icons.SymOutlined
import app.vela.ui.map.MapViewModel
import app.vela.ui.settings.*

/** Settings > What Google gets: one choice of three, what that gives Google and what it does not, then
 *  each thing it is asked, how often, and what this phone keeps. */
@Composable
internal fun PrivacySettingsScreen(vm: MapViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val google = !GoogleFree.on.value
    val tor = google && HideAddress.on.value
    // Tor's library has no build for 32-bit x86: no row there, unless the setting came with a backup.
    val torHere = remember { TorLink.supported(context) } || HideAddress.on.value
    SettingsScaffold(stringResource(R.string.set_google_gets), onBack) { topRow ->
        SettingsGroup {
            if (torHere) {
                Way(SymOutlined.Shield, R.string.set_google_tor, R.string.set_google_tor_gives, tor, topRow) {
                    GoogleFree.set(context, false)
                    if (HideAddress.on.value) HideAddress.comeBack(context) else HideAddress.set(context, true)
                }
                GroupDivider()
            }
            Way(SymOutlined.Language, R.string.set_google_direct, R.string.set_google_direct_gives, google && !tor, if (torHere) Modifier else topRow) {
                GoogleFree.set(context, false)
                HideAddress.set(context, false)
            }
            GroupDivider()
            // Tor stays as it was set, for the day Google is asked again.
            Way(SymOutlined.Map, R.string.set_google_none, R.string.set_google_none_gives, !google) { GoogleFree.set(context, true) }
        }
        if (tor) torSays()?.let { PageIntro(it) }
        PageIntro(stringResource(if (!google) R.string.settings_google_free_hint else if (tor) R.string.hide_address_ask_yes_costs else R.string.settings_data_privacy_hint))

        val seesIp = google && (!tor || HideAddress.paused.value)
        SettingsGroup(title = stringResource(R.string.set_gets)) {
            if (google) {
                InfoRow(SymOutlined.Search, stringResource(R.string.set_gets_search), stringResource(R.string.set_gets_search_how))
                GroupDivider()
                InfoRow(SymOutlined.Directions, stringResource(R.string.set_gets_trips), stringResource(R.string.set_gets_trips_how))
                if (seesIp) {
                    GroupDivider()
                    InfoRow(SymOutlined.Smartphone, stringResource(R.string.set_gets_ip), stringResource(R.string.set_gets_ip_how))
                }
            } else {
                // A shared short link can still be asked about, once, with no cookies.
                if (GoogleFree.resolveLinks.value) InfoRow(SymOutlined.Link, stringResource(R.string.set_gets_links), stringResource(R.string.set_gets_links_how))
                else InfoRow(SymOutlined.PublicOff, stringResource(R.string.set_gets_nothing), stringResource(R.string.set_gets_nothing_how))
                GroupDivider()
                ToggleRow(
                    label = stringResource(R.string.settings_google_free_links),
                    checked = GoogleFree.resolveLinks.value,
                    onCheckedChange = { GoogleFree.setResolveLinks(context, it) },
                    hint = stringResource(R.string.settings_google_free_links_hint),
                )
            }
        }
        if (google) SettingsGroup(title = stringResource(R.string.set_never)) {
            if (!seesIp) {
                InfoRow(SymOutlined.Shield, stringResource(R.string.set_gets_ip), stringResource(R.string.set_never_ip_how))
                GroupDivider()
            }
            InfoRow(SymOutlined.Home, stringResource(R.string.set_never_home), stringResource(R.string.set_never_home_how))
            GroupDivider()
            InfoRow(SymOutlined.Person, stringResource(R.string.set_never_account), stringResource(R.string.set_never_account_how))
        }

        Spacer(Modifier.height(8.dp))
        SettingsGroup {
            if (google) {
                FoldRow(SettingsFold.GOOGLE_USES, SymOutlined.Tune, stringResource(R.string.set_asks_state)) {
                    Hint(stringResource(R.string.settings_google_uses_hint))
                    GoogleUsesRows(vm)
                }
                GroupDivider()
            }
            FoldRow(SettingsFold.GOOGLE_ASKED, SymOutlined.List, askedLine()) { GoogleUsageRows() }
            if (google) {
                GroupDivider()
                FoldRow(SettingsFold.GOOGLE_SESSION, SymOutlined.Refresh, sessionLine()) { SessionRows() }
            }
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                GroupDivider()
                MapsLinksFold()
            }
        }
        SettingsGroup {
            SettingRow(
                SymOutlined.Policy, stringResource(R.string.set_policy), stringResource(R.string.set_policy_state),
                anchor = stringResource(R.string.settings_privacy_button), end = { RowEnd(SymOutlined.OpenInNew) },
            ) {
                runCatching {
                    context.startActivity(
                        android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(app.vela.core.config.VelaLinks.privacy()))
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
            GroupDivider()
            FoldRow(SettingsFold.HISTORY, SymOutlined.History, stringResource(R.string.set_history_state)) { HistoryRows(vm) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** One of the three ways to use Google, or not. */
@Composable
private fun Way(icon: ImageVector, title: Int, gives: Int, picked: Boolean, modifier: Modifier = Modifier, onPick: () -> Unit) {
    SettingRow(
        icon, stringResource(title), stringResource(gives),
        modifier = modifier.semantics { selected = picked; role = Role.RadioButton },
        end = { ChoiceMark(picked) },
        onClick = onPick,
    )
}

/** How Tor is doing while it is not simply connected, or null. */
@Composable
private fun torSays(): String? {
    if (HideAddress.paused.value) return stringResource(R.string.tor_card_paused)
    val percent = TorLink.percent.value
    return when (TorLink.state.value) {
        TorLink.State.OFF, TorLink.State.CONNECTED -> null
        TorLink.State.CONNECTING ->
            if (percent in 1..99) stringResource(R.string.hide_address_connecting_percent, percent) else stringResource(R.string.hide_address_connecting)
        TorLink.State.UNREACHABLE -> stringResource(R.string.hide_address_unreachable)
        TorLink.State.UNSUPPORTED -> stringResource(R.string.hide_address_unsupported)
    }
}

/** How long one Google session lives (2026-09-23, web/SessionRotation): a saved cookie is a history
 *  without a name, and a new one gets Google's limited view. */
@Composable
private fun SessionRows() {
    val context = LocalContext.current
    val rot = app.vela.web.SessionRotation
    Hint(stringResource(R.string.settings_google_session_hint))
    if (app.vela.web.GoogleStanding.limited.value) Hint(stringResource(R.string.settings_google_session_limited))
    listOf(
        rot.WEEK to R.string.settings_google_session_week,
        rot.DAY to R.string.settings_google_session_day,
        rot.LAUNCH to R.string.settings_google_session_launch,
    ).forEach { (key, label) -> SelectableRow(stringResource(label), rot.mode.value == key, { rot.setMode(context, key) }) }
    // What "every time" costs, shown once it is picked, so nobody wonders why the most
    // private option is not the default (user 2026-09-23).
    if (rot.mode.value == rot.LAUNCH) Hint(stringResource(R.string.settings_google_session_launch_hint))
    TonalLine(R.string.settings_google_session_now) {
        rot.startNewNow(context)
        android.widget.Toast.makeText(context, context.getString(R.string.settings_google_session_done), android.widget.Toast.LENGTH_SHORT).show()
    }
    ToggleRow(
        label = stringResource(R.string.settings_block_google_telemetry),
        checked = app.vela.web.GoogleTelemetry.block.value,
        onCheckedChange = { app.vela.web.GoogleTelemetry.set(context, it) },
        hint = stringResource(R.string.settings_block_google_telemetry_hint),
    )
}

/** Clear history (issue #425): one button for what used to be spread over three screens. Confirmed,
 *  since it cannot be undone. */
@Composable
private fun HistoryRows(vm: MapViewModel) {
    val context = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    Hint(stringResource(R.string.settings_clear_history_hint))
    TonalLine(R.string.settings_clear_history) { confirm = true }
    if (!confirm) return
    app.vela.ui.VelaDialog(
        onDismissRequest = { confirm = false },
        title = stringResource(R.string.settings_clear_history_confirm_title),
        confirmText = stringResource(R.string.settings_clear_history_action),
        onConfirm = {
            vm.clearAllHistory()
            confirm = false
            android.widget.Toast.makeText(context, context.getString(R.string.settings_clear_history_done), android.widget.Toast.LENGTH_SHORT).show()
        },
        dismissText = stringResource(android.R.string.cancel),
        onDismiss = { confirm = false },
    ) {
        Text(stringResource(R.string.settings_clear_history_confirm_body), style = MaterialTheme.typography.bodyMedium)
    }
}

/** A button on a line of its own, inside a line that is open. */
@Composable
private fun TonalLine(label: Int, onClick: () -> Unit) {
    Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        FilledTonalButton(modifier = Modifier.dpadHighlight(ButtonDefaults.filledTonalShape), onClick = onClick) { Text(stringResource(label)) }
    }
}

/** How many requests went to Google, today and over the last week, by purpose (2026-09-25,
 *  core/net/GoogleUsage). Read when the page opens; the numbers are a snapshot, not live. */
@Composable
private fun GoogleUsageRows() {
    val today = remember { app.vela.diag.GoogleUsageStore.today() }
    val week = remember { app.vela.diag.GoogleUsageStore.week() }
    val avg = remember { app.vela.diag.GoogleUsageStore.weekDailyAverage() }
    Hint(stringResource(R.string.settings_google_usage_hint))
    if (week.isEmpty()) {
        Hint(stringResource(R.string.settings_google_usage_none))
        return
    }
    Text(
        stringResource(R.string.settings_google_usage_summary, today.sumOf { it.second }, avg),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )
    val todayMap = today.toMap()
    week.forEach { (kind, n) ->
        Text(
            stringResource(R.string.settings_google_usage_row, googleUsageLabel(kind), todayMap[kind] ?: 0, n),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun googleUsageLabel(kind: String): String = when {
    kind == "search" -> stringResource(R.string.google_usage_kind_search)
    kind == "nearby places" -> stringResource(R.string.google_usage_kind_nearby)
    kind == "place details" -> stringResource(R.string.google_usage_kind_details)
    kind == "photos" -> stringResource(R.string.google_usage_kind_photos)
    kind == "reviews" -> stringResource(R.string.google_usage_kind_reviews)
    kind == "images" -> stringResource(R.string.google_usage_kind_images)
    kind == "directions" -> stringResource(R.string.google_usage_kind_directions)
    kind == "suggestions" -> stringResource(R.string.google_usage_kind_suggestions)
    kind == "street view" -> stringResource(R.string.google_usage_kind_streetview)
    kind == "pin addresses" -> stringResource(R.string.google_usage_kind_pins)
    kind == "session" -> stringResource(R.string.google_usage_kind_session)
    kind == "shared list" -> stringResource(R.string.google_usage_kind_lists)
    kind == "page resources" -> stringResource(R.string.google_usage_kind_page_resources)
    kind.startsWith("page: ") -> stringResource(R.string.google_usage_kind_page, kind.removePrefix("page: "))
    else -> stringResource(R.string.google_usage_kind_other)
}

/** Whether Android hands Google Maps links to the app (issue #614). Android 12+ never lets an app
 *  verify someone else's domain, so the links open in the browser, or in a Google app that has
 *  verified them, until they are switched on under the app's "Open by default" page. A host a Google
 *  app has verified cannot be switched on while that app's own "Open supported links" is on. The line
 *  shows the state, and what is in it says so and opens that page. */
@Composable
private fun MapsLinksFold() {
    val context = LocalContext.current
    var state by remember { mutableStateOf(mapsLinkState(context)) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) state = mapsLinkState(context)
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    FoldRow(SettingsFold.GOOGLE_LINKS, SymOutlined.Link, mapsLinksLine(state)) {
        Hint(
            stringResource(
                when (state) {
                    2 -> R.string.settings_maps_links_on
                    1 -> R.string.settings_maps_links_partial
                    else -> R.string.settings_maps_links_off
                }
            )
        )
        // A host another app has verified (Google Maps, the Google app) cannot be selected here
        // while that app opens its supported links: Android refuses the selection.
        if (state < 2) Hint(stringResource(R.string.settings_maps_links_owned))
        TonalLine(R.string.settings_maps_links_open) {
            runCatching {
                context.startActivity(
                    android.content.Intent(
                        android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS,
                        android.net.Uri.parse("package:" + context.packageName),
                    ),
                )
            }
        }
    }
}

/** 0 = off, 1 = some of the Google Maps hosts, 2 = all of them. */
private fun mapsLinkState(context: android.content.Context): Int = runCatching {
    if (android.os.Build.VERSION.SDK_INT < 31) return 0
    val m = context.getSystemService(android.content.pm.verify.domain.DomainVerificationManager::class.java)
    val st = m.getDomainVerificationUserState(context.packageName) ?: return 0
    if (!st.isLinkHandlingAllowed) return 0
    val hosts = st.hostToStateMap
    val on = hosts.count { it.value != android.content.pm.verify.domain.DomainVerificationUserState.DOMAIN_STATE_NONE }
    when { on == 0 -> 0; on < hosts.size -> 1; else -> 2 }
}.getOrDefault(0)
