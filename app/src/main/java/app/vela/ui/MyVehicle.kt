package app.vela.ui

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import app.vela.core.data.CritAir
import app.vela.core.data.EngineFuel
import app.vela.core.data.FuelReader
import app.vela.core.data.VehicleKind

/**
 * What the driver drives: Settings > Driving "My vehicle". It picks the rule of a low-emission zone and
 * the fuel whose price is shown first, and says that a toll is the price of a car. Kept on the phone and
 * sent to nobody.
 */
object MyVehicle {
    val kind = mutableStateOf(VehicleKind.CAR)
    val fuel = mutableStateOf(EngineFuel.GASOLINE)

    /** The Crit'Air sticker, null until the driver has said. */
    val sticker = mutableStateOf<CritAir?>(null)

    /** A badge or an account pays the French tolls with no barrier, so nobody has to be reminded. */
    val tollBadge = mutableStateOf(false)

    fun init(context: Context) = prefs(context).run {
        kind.value = VehicleKind.of(getString(KEY_KIND, null))
        fuel.value = EngineFuel.of(getString(KEY_FUEL, null))
        sticker.value = CritAir.of(getString(KEY_STICKER, null))
        tollBadge.value = getBoolean(KEY_BADGE, false)
    }

    fun setKind(context: Context, v: VehicleKind) { kind.value = v; prefs(context).edit().putString(KEY_KIND, v.key).apply() }
    fun setFuel(context: Context, v: EngineFuel) { fuel.value = v; prefs(context).edit().putString(KEY_FUEL, v.key).apply() }
    fun setSticker(context: Context, v: CritAir) { sticker.value = v; prefs(context).edit().putString(KEY_STICKER, v.code).apply() }

    fun setTollBadge(context: Context, v: Boolean) {
        tollBadge.value = v
        prefs(context).edit().putBoolean(KEY_BADGE, v).apply()
        if (v) OpenTollWatch.paid(context, OpenTollWatch.dues.value.map { it.paySite })
    }

    fun fuelReader() = FuelReader(fuel.value, french = AppLocale.effective().language == "fr")

    private fun prefs(c: Context) = c.getSharedPreferences("vela_settings", Context.MODE_PRIVATE)
    private const val KEY_KIND = "vehicle_kind"
    private const val KEY_FUEL = "vehicle_fuel"
    private const val KEY_STICKER = "vehicle_critair"
    private const val KEY_BADGE = "toll_badge_fr"
}
