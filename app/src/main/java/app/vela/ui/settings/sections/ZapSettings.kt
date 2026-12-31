package app.vela.ui.settings.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.core.data.RoadZaps
import app.vela.ui.RoadReport
import app.vela.ui.RoadZap
import app.vela.ui.dpadFieldEscape
import app.vela.ui.dpadHighlight
import app.vela.ui.icons.SymOutlined
import app.vela.ui.map.MapViewModel
import app.vela.ui.settings.*
import app.vela.wallet.ZapWallet
import kotlinx.coroutines.launch

/** Settings > Zaps: how much a thank-you is, who pays it, the wallet, and where the driver's own arrive. */
@Composable
internal fun ZapSettingsScreen(vm: MapViewModel, onBack: () -> Unit, onOpenReports: () -> Unit) {
    val context = LocalContext.current
    val own = RoadZap.ownWallet.value
    SettingsScaffold(stringResource(R.string.set_zaps), onBack) { topRow ->
        PageIntro(stringResource(R.string.set_zaps_intro))
        // Zaps that wait at the mint come in when the page opens, whichever line is open.
        var received by remember { mutableStateOf(0L) }
        LaunchedEffect(ZapWallet.on.value) { if (ZapWallet.on.value) received += ZapWallet.sync() }
        if (received > 0) SettingsGroup { Hint(stringResource(R.string.zap_wallet_received, received)) }
        if (!RoadReport.on.value) SettingsGroup {
            Hint(stringResource(R.string.set_zaps_need_reports))
            SettingRow(SymOutlined.Warning, stringResource(R.string.set_zaps_open_reports), stringResource(R.string.set_reports_off), topRow, onClick = onOpenReports)
        }
        SettingsGroup {
            FoldRow(SettingsFold.ZAP_AMOUNT, SymOutlined.Bolt, zapAmountLine(), if (RoadReport.on.value) topRow else Modifier) {
                (listOf(0) + RoadZaps.AMOUNTS).forEach { n ->
                    SelectableRow(
                        label = if (n == 0) stringResource(R.string.settings_road_zap_off) else satsLine(n.toLong()),
                        selected = RoadZap.sats.value == n,
                        onClick = { RoadZap.setSats(context, n) },
                    )
                }
                val typed = RoadZap.sats.value.takeIf { it > 0 && it !in RoadZaps.AMOUNTS }
                var typing by remember { mutableStateOf(false) }
                SelectableRow(
                    label = if (typed == null) stringResource(R.string.sats_custom) else stringResource(R.string.sats_custom_set, satsLine(typed.toLong())),
                    selected = typed != null,
                    onClick = { typing = true },
                )
                if (typing) CustomZapDialog { typing = false }
                Hint(stringResource(R.string.settings_road_zap_hint, RoadZaps.MAX_PER_DAY))
                dollarsNote()?.let { Hint(it) }
            }
            GroupDivider()
            FoldRow(SettingsFold.ZAP_PAYER, SymOutlined.Person, zapPayerLine()) {
                if (ZapWallet.supported) {
                    SelectableRow(stringResource(R.string.zap_wallet_payer_in_app), !own, { RoadZap.setOwnWallet(context, false) })
                    SelectableRow(stringResource(R.string.zap_wallet_payer_own), own, { RoadZap.setOwnWallet(context, true) })
                }
                if (own) ConnectedWalletRows(vm)
            }
            // A wallet with sats stays in reach when another one pays.
            if (!own || ZapWallet.on.value) {
                GroupDivider()
                FoldRow(SettingsFold.ZAP_WALLET, SymOutlined.CurrencyBitcoin, zapWalletLine()) { ZapWalletRows() }
            }
        }
        SettingsGroup {
            FoldRow(SettingsFold.ZAP_RECEIVE, SymOutlined.Favorite, zapReceiveLine()) { RoadZapReceiveRows(vm) }
            if (RoadZap.sats.value > 0) {
                GroupDivider()
                FoldRow(SettingsFold.ZAP_TEST, SymOutlined.Refresh, null) { ZapMyselfRows(vm) }
            }
        }
        // Asked on the page and not inside a line that may be closed.
        ReceiveHereQuestion()
        Spacer(Modifier.height(24.dp))
    }
}

/** The test of both sides: a zap from the driver's wallet to the driver's own address. */
@Composable
private fun ZapMyselfRows(vm: MapViewModel) {
    val context = LocalContext.current
    var status by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(
            stringResource(R.string.zap_self_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
        status?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
        }
        Spacer(Modifier.height(8.dp))
        androidx.compose.material3.FilledTonalButton(
            modifier = Modifier.dpadHighlight(CircleShape),
            enabled = !running,
            onClick = {
                running = true
                status = context.getString(R.string.zap_self_running)
                vm.zapMyself { status = it.read(context); running = false }
            },
        ) { Text(stringResource(R.string.zap_self_button, RoadZap.sats.value)) }
    }
}

/** The driver's own wallet, connected through Nostr Wallet Connect. */
@Composable
private fun ConnectedWalletRows(vm: MapViewModel) {
    val context = LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var status by remember { mutableStateOf<Int?>(null) }
    val wallet = RoadZap.wallet.value
    Hint(stringResource(R.string.zap_wallet_payer_own_hint))
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            if (wallet == null) stringResource(R.string.settings_road_zap_no_wallet) else stringResource(R.string.settings_road_zap_wallet, wallet),
            style = MaterialTheme.typography.bodyLarge,
        )
        status?.let {
            Text(
                stringResource(it),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        androidx.compose.material3.FilledTonalButton(
            modifier = Modifier.dpadHighlight(CircleShape),
            onClick = {
                if (wallet != null) {
                    RoadZap.disconnect(context)
                    status = null
                } else {
                    val text = clipboard.getText()?.text.orEmpty()
                    status = R.string.settings_road_zap_checking
                    vm.connectRoadZapWallet(text) { res ->
                        status = res
                        // The string can spend from the wallet: once kept, it leaves the clipboard.
                        if (RoadZap.wallet.value != null) clipboard.setText(androidx.compose.ui.text.AnnotatedString(""))
                    }
                }
            },
        ) {
            Text(stringResource(if (wallet != null) R.string.settings_road_zap_remove else R.string.settings_road_zap_paste))
        }
    }
}

/**
 * Asked once when there is a zap wallet and the zaps go to an address the driver published before:
 * do they want them in the wallet? A tap outside the question leaves it for the next visit.
 */
@Composable
private fun ReceiveHereQuestion() {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var later by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Int?>(null) }
    val other = ZapWallet.receivesElsewhere() ?: return
    if (later) return
    app.vela.ui.VelaDialog(
        onDismissRequest = { later = true },
        title = stringResource(R.string.zap_receive_q),
        confirmText = stringResource(R.string.zap_receive_yes),
        onConfirm = {
            if (status != R.string.settings_road_receive_publishing) {
                status = R.string.settings_road_receive_publishing
                // Published: the address is the wallet's from then on, and the question goes.
                scope.launch { if (!ZapWallet.publishAddress()) status = R.string.settings_road_receive_failed }
            }
        },
        dismissText = stringResource(R.string.zap_receive_keep),
        onDismiss = { RoadZap.chooseReceive(context) },
    ) {
        Text(stringResource(R.string.zap_receive_q_body, other))
        status?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp)) }
    }
}

/** Receiving zaps: the Lightning address published on the report key's profile. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun RoadZapReceiveRows(vm: MapViewModel) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var status by remember { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf(false) }
    val address = RoadZap.receive.value
    val zapWallet = ZapWallet
    val here = zapWallet.on.value && address != null && address == zapWallet.address.value
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(
            stringResource(if (here) R.string.zap_receive_here_hint else R.string.settings_road_receive_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            when {
                address == null -> stringResource(R.string.settings_road_receive_unset)
                here -> stringResource(R.string.zap_receive_here)
                else -> stringResource(R.string.settings_road_receive_current, address)
            },
            style = MaterialTheme.typography.bodyLarge,
        )
        if (here) Text(address.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        status?.let {
            Text(
                stringResource(it),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (zapWallet.on.value && zapWallet.address.value != null && !here) {
                androidx.compose.material3.FilledTonalButton(
                    modifier = Modifier.dpadHighlight(CircleShape),
                    onClick = {
                        status = R.string.settings_road_receive_publishing
                        scope.launch { status = if (zapWallet.publishAddress()) R.string.settings_road_receive_zaps else R.string.settings_road_receive_failed }
                    },
                ) { Text(stringResource(R.string.zap_wallet_use_address)) }
            }
            // With a zap wallet, an address typed by hand is the rare case: it stands back.
            if (zapWallet.on.value) {
                androidx.compose.material3.TextButton(modifier = Modifier.dpadHighlight(CircleShape), onClick = { editing = true }) {
                    Text(stringResource(R.string.zap_receive_other))
                }
            } else {
                androidx.compose.material3.FilledTonalButton(modifier = Modifier.dpadHighlight(CircleShape), onClick = { editing = true }) {
                    Text(stringResource(R.string.settings_road_receive_set))
                }
            }
            if (address != null) {
                androidx.compose.material3.TextButton(
                    modifier = Modifier.dpadHighlight(CircleShape),
                    onClick = {
                        status = R.string.settings_road_receive_publishing
                        vm.setRoadZapAddress(null) { status = it }
                    },
                ) { Text(stringResource(R.string.settings_road_receive_remove)) }
            }
        }
    }
    if (editing) {
        var draft by remember { mutableStateOf(address.takeIf { !here }.orEmpty()) }
        app.vela.ui.VelaDialog(
            onDismissRequest = { editing = false },
            title = stringResource(R.string.settings_road_receive_title),
            confirmText = stringResource(R.string.settings_road_receive_publish),
            onConfirm = {
                editing = false
                status = R.string.settings_road_receive_publishing
                vm.setRoadZapAddress(draft) { status = it }
            },
            dismissText = stringResource(R.string.list_cancel),
            onDismiss = { editing = false },
        ) {
            androidx.compose.material3.OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.trim().take(120) },
                singleLine = true,
                label = { Text(stringResource(R.string.settings_road_receive_field)) },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email),
                modifier = Modifier.fillMaxWidth().dpadHighlight().dpadFieldEscape(),
            )
        }
    }
}
