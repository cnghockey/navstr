package app.vela.ui.place

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.core.model.BitcoinInfo
import app.vela.ui.icons.Sym
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * How a place takes bitcoin and when somebody last checked it (SPEC 5.9). Shops change and lists go
 * stale, so the date is always there, and an old one says to ask before you order.
 */
@Composable
internal fun BitcoinLine(info: BitcoinInfo, ink: Color, dim: Color, modifier: Modifier = Modifier, icon: Dp = 16.dp, gap: Dp = 5.dp) {
    val pays = BitcoinWords.pays(info)?.let { stringResource(it) }
    val age = BitcoinWords.checked(info, LocalDate.now())
    val checked = age.month?.let { stringResource(age.text, BitcoinWords.month(it, app.vela.ui.AppLocale.effective())) } ?: stringResource(age.text)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(Sym.CurrencyBitcoin, contentDescription = null, tint = BitcoinOrange, modifier = Modifier.size(icon))
        Text(
            buildAnnotatedString {
                if (pays != null) withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = ink)) { append(pays) }
                withStyle(SpanStyle(color = dim)) { append(if (pays != null) "  ·  $checked" else checked) }
            },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = gap),
        )
    }
}

internal val BitcoinOrange = Color(0xFFF7931A)

/** The words of [BitcoinLine], for the phone and the car. */
internal object BitcoinWords {
    /** After this long without a check the line says to ask first. */
    private const val OLD_MONTHS = 12L

    class Checked(val text: Int, val month: LocalDate? = null)

    /** Null for an ATM: its kind says what it is. */
    fun pays(b: BitcoinInfo): Int? = when {
        b.atm -> null
        b.needsApp -> R.string.bitcoin_pays_app
        b.lightning == true -> R.string.bitcoin_pays_lightning
        b.lightning == false -> R.string.bitcoin_pays_onchain
        else -> R.string.bitcoin_pays
    }

    fun checked(b: BitcoinInfo, today: LocalDate): Checked {
        val day = b.checked?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return Checked(R.string.bitcoin_checked_never)
        return Checked(if (day < today.minusMonths(OLD_MONTHS)) R.string.bitcoin_checked_old else R.string.bitcoin_checked, day)
    }

    /** "March 2026", "mars 2026". */
    fun month(day: LocalDate, locale: java.util.Locale): String = DateTimeFormatter.ofPattern("LLLL yyyy", locale).format(day)

    /** The car's row: one line of plain text. */
    fun row(b: BitcoinInfo, locale: java.util.Locale, words: (Int, String?) -> String): String {
        val age = checked(b, LocalDate.now())
        return listOfNotNull(pays(b)?.let { words(it, null) }, words(age.text, age.month?.let { month(it, locale) })).joinToString(" · ")
    }
}
