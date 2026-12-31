package app.vela.core.data

/** What the driver drives, where a toll or a city makes a difference between vehicles. [critAir] is
 *  the column of the low-emission zone rules it is in ([LowEmissionZone.rules]). */
enum class VehicleKind(val key: String, val critAir: String) {
    CAR("car", "car"),
    MOTORCYCLE("motorcycle", "two"),
    VAN("van", "van"),
    /** A camper up to 3 m high and 3.5 t: on its papers it is a car. */
    CAMPER("camper", "car"),
    /** Over 3 m high or 3.5 t. */
    LARGE("large", "truck");

    /** The toll files hold the price of a two-axle car, which these can pay more or less than. */
    val ownToll: Boolean get() = this != CAR && this != VAN

    companion object {
        fun of(key: String?): VehicleKind = entries.firstOrNull { it.key == key } ?: CAR
    }
}

/** What goes in the tank. A fuel price shows this one first. */
enum class EngineFuel(val key: String) {
    GASOLINE("gasoline"), DIESEL("diesel"), E85("e85"), ELECTRIC("electric");

    companion object {
        fun of(key: String?): EngineFuel = entries.firstOrNull { it.key == key } ?: GASOLINE
    }
}

/** The French Crit'Air stickers, from the cleanest to a vehicle that gets none. [code] is the name in
 *  the zone files. */
enum class CritAir(val code: String) {
    ELECTRIC("EL"), ONE("V1"), TWO("V2"), THREE("V3"), FOUR("V4"), FIVE("V5"), NONE("NC");

    companion object {
        fun of(code: String?): CritAir? = entries.firstOrNull { it.code == code }
    }
}
