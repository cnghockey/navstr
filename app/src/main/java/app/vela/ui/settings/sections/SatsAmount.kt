package app.vela.ui.settings.sections

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.core.data.RoadZaps
import app.vela.core.data.SatsUsd
import app.vela.ui.AppLocale
import app.vela.ui.NavStr
import app.vela.ui.RoadZap
import app.vela.ui.VelaDialog
import app.vela.ui.dpadFieldEscape
import app.vela.ui.dpadHighlight
import app.vela.ui.formatUsd
import app.vela.ui.settings.SelectableRow
import app.vela.wallet.ZapWallet
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private fun grouped(n: Long): String = NumberFormat.getIntegerInstance().format(n)

/** [text], which says [sats], with their worth in brackets: "210 sats (about US$0.10)". */
@Composable
internal fun withDollars(text: String, sats: Long): String {
    val cents = if (sats > 0) SatsUsd.cents(sats) else null
    return when (cents) {
        null -> text
        0L -> stringResource(R.string.sats_usd_under, text, formatUsd(1))
        else -> stringResource(R.string.sats_usd_about, text, formatUsd(cents))
    }
}

/** "2,100 sats (about US$1)" */
@Composable
internal fun satsLine(sats: Long): String = withDollars(stringResource(R.string.top_sats, grouped(sats)), sats)

/** How good the dollars on a page are, or null when it shows none. */
@Composable
internal fun dollarsNote(): String? = SatsUsd.cents(1)?.let {
    val day = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(AppLocale.effective()).format(LocalDate.parse(SatsUsd.SET_ON))
    stringResource(R.string.sats_usd_note, day)
}

/** What was [typed] as an amount from 1 to [max] sats, or null. */
internal fun typedSats(typed: String, max: Long): Long? = typed.toLongOrNull()?.takeIf { it in 1..max }

/** A field for an amount of sats. The line below it says the worth, or the limits while the amount is not one. */
@Composable
internal fun SatsField(typed: String, max: Long, onTyped: (String) -> Unit) {
    val sats = typedSats(typed, max)
    OutlinedTextField(
        value = typed, onValueChange = { t -> onTyped(t.filter { it in '0'..'9' }.take(7)) }, singleLine = true,
        label = { Text(stringResource(R.string.sats_field)) },
        supportingText = { Text(if (sats == null) stringResource(R.string.sats_range, grouped(max)) else satsLine(sats)) },
        isError = typed.isNotEmpty() && sats == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth().dpadHighlight().dpadFieldEscape(),
    )
}

/** The amount of a zap, typed. */
@Composable
internal fun CustomZapDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    var typed by remember { mutableStateOf(RoadZap.sats.value.takeIf { it > 0 }?.toString().orEmpty()) }
    VelaDialog(
        onDismissRequest = onClose,
        title = stringResource(R.string.zap_custom_title),
        confirmText = stringResource(R.string.list_save),
        onConfirm = { typedSats(typed, RoadZaps.MAX_SATS.toLong())?.let { RoadZap.setSats(context, it.toInt()); onClose() } },
        dismissText = stringResource(R.string.list_cancel),
        onDismiss = onClose,
    ) {
        Text(stringResource(R.string.zap_custom_body))
        Spacer(Modifier.height(8.dp))
        SatsField(typed, RoadZaps.MAX_SATS.toLong()) { typed = it }
    }
}

/** Opens [invoice] in a Lightning wallet on this phone. False when there is none. */
internal fun openInvoice(context: Context, invoice: String): Boolean = runCatching {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("lightning:$invoice")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.isSuccess

/** [invoice] for a wallet on another device: the code to scan, and a button that copies it. */
@Composable
internal fun InvoiceCode(invoice: String) {
    val clipboard = LocalClipboardManager.current
    Spacer(Modifier.height(12.dp))
    Qr(invoice)
    Spacer(Modifier.height(12.dp))
    Tonal(R.string.zap_wallet_add_copy) { clipboard.setText(AnnotatedString(invoice)) }
}

private val DONATIONS = listOf(210L, 2_100L, 21_000L)
private const val MAX_DONATION = 1_000_000L

/** A donation to NavSTR: pick an amount, and a Lightning wallet opens with it. */
@Composable
internal fun DonateDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    var pick by remember { mutableStateOf<Long?>(DONATIONS[1]) } // null: the typed one
    var typed by remember { mutableStateOf("") }
    var asked by remember { mutableStateOf<Long?>(null) }
    var invoice by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    fun open(code: String) { problem = if (openInvoice(context, code)) null else context.getString(R.string.zap_wallet_add_no_app) }
    LaunchedEffect(asked) {
        val code = ZapWallet.donation(asked ?: return@LaunchedEffect)
        invoice = code
        if (code != null) open(code) else { asked = null; problem = context.getString(R.string.donate_failed, NavStr.TIP_ADDRESS) }
    }
    val code = invoice
    val sats = pick ?: typedSats(typed, MAX_DONATION)
    VelaDialog(
        onDismissRequest = onClose,
        title = stringResource(R.string.settings_support_button),
        confirmText = stringResource(R.string.zap_wallet_add_open),
        onConfirm = { if (code != null) open(code) else if (sats != null && asked == null) { problem = null; asked = sats } },
        dismissText = stringResource(R.string.zap_wallet_close),
        onDismiss = onClose,
    ) {
        when {
            code != null -> { Text(stringResource(R.string.donate_pay, satsLine(asked ?: 0))); InvoiceCode(code) }
            asked != null -> Text(stringResource(R.string.zap_wallet_add_wait))
            else -> {
                Text(stringResource(R.string.donate_body))
                Spacer(Modifier.height(8.dp))
                DONATIONS.forEach { n -> SelectableRow(satsLine(n), pick == n, { pick = n }) }
                SelectableRow(stringResource(R.string.sats_custom), pick == null, { pick = null })
                if (pick == null) SatsField(typed, MAX_DONATION) { typed = it }
                dollarsNote()?.let { Body(it) }
            }
        }
        problem?.let { Body(it, MaterialTheme.colorScheme.error) }
    }
}
