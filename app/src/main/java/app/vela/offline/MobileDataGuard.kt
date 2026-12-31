package app.vela.offline

/**
 * Stops a map download that someone started on Wi-Fi when the phone goes over to mobile data
 * (SPEC 7.1). A region is several files and a country many regions, and each file opens a
 * connection of its own: the next one would go over mobile data with no word to the user.
 *
 * [onMobileData] reads the network in use. [clock] is in milliseconds.
 */
class MobileDataGuard(private val onMobileData: () -> Boolean, private val clock: () -> Long) {
    private var agreed = true
    private var stopped = false
    private var lookedAt = 0L

    /** A download starts. [agreed]: the user said yes to mobile data, or the caller has its own
     *  rule for it (the automatic updates). */
    @Synchronized
    fun begin(agreed: Boolean) {
        this.agreed = agreed
        stopped = false
        lookedAt = clock() - LOOK_EVERY_MS
    }

    /** Must the download end here? Asked for every piece of a file, so it looks at the network once
     *  in [LOOK_EVERY_MS]. Once true, it stays true until the next [begin]. */
    @Synchronized
    fun stops(): Boolean {
        if (agreed || stopped) return stopped
        val now = clock()
        if (now - lookedAt < LOOK_EVERY_MS) return false
        lookedAt = now
        stopped = onMobileData()
        return stopped
    }

    companion object {
        const val LOOK_EVERY_MS = 500L
    }
}
