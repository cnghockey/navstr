package app.vela.ui.map

/**
 * NavSTR's color for what the map is asked about: the route, the pins and the driver's own dot are
 * the logo's purple, over a map that keeps to grays (`MapColors.CALM`). By night the route and the
 * dot take a lighter purple, 4:1 against the dark map; the logo's own is 2:1 there. Traffic keeps
 * its amber and red, a shared trip its green (`TripSharing.LINE`), bitcoin its orange.
 */
internal object MapInk {
    const val PURPLE = "#691EC8"
    /** Also the car's route and the drive notification's, which have one color for day and night. */
    const val PURPLE_LIT = "#9250F0"

    fun lit(dark: Boolean) = if (dark) PURPLE_LIT else PURPLE

    /** The edge of the route line. */
    fun edge(dark: Boolean) = if (dark) "#1E0B3D" else "#3B0F73"

    /** The routes not picked, "fill|edge": pale by day, and by night a fill no road has inside a
     *  pale edge. */
    fun others(dark: Boolean) = if (dark) "#6C55A0|#CFB3FF" else "#D3C2EE|#8A63C6"

    /** The edge of the white arrows drawn in the route line at a turn, on any route color. */
    const val ARROW_EDGE = "#2A0A55"

    /** The road ahead while the drive is paused: pale, so it reads as on hold. */
    const val PAUSED = "#B9A6E0"
}
