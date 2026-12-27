package app.vela.car

import androidx.annotation.StringRes
import androidx.car.app.CarContext

/** A string in Vela's language. The car context's own resources take the head unit's
 *  configuration, its language included, so car text reads the application's, which follow the
 *  language picked in Settings and its changes (SPEC 9.4). */
fun CarContext.appString(@StringRes id: Int, vararg args: Any?): String {
    val app = applicationContext
    return if (args.isEmpty()) app.getString(id) else app.getString(id, *args)
}

/** How a place takes bitcoin and when that was checked, as one line for a row (SPEC 5.9). */
internal fun CarContext.bitcoinText(b: app.vela.core.model.BitcoinInfo): String =
    app.vela.ui.place.BitcoinWords.row(b, app.vela.ui.AppLocale.effective()) { id, arg -> if (arg == null) appString(id) else appString(id, arg) }
