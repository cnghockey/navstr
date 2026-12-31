package app.vela.offline

import kotlinx.coroutines.delay

/**
 * Stops a download that someone started on Wi-Fi when the phone goes over to mobile data
 * (SPEC 7.1). A region is several files and a country many regions, and each file opens a
 * connection of its own: the next one would go over mobile data with no word to the user.
 *
 * [onMobileData] reads the network in use. [clock] is in milliseconds, and [pause] waits that long.
 */
class MobileDataGuard(
    private val onMobileData: () -> Boolean,
    private val clock: () -> Long,
    private val pause: suspend (Long) -> Unit = { delay(it) },
) {
    @Volatile private var agreed = true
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

    /** [stops] after a file failed. When Wi-Fi goes, the open file fails first, then the phone has
     *  no network for a second or two, and only then mobile data: look for [SETTLE_MS]. */
    suspend fun stopsAfterFailure(): Boolean {
        if (agreed) return false
        repeat((SETTLE_MS / LOOK_EVERY_MS).toInt()) {
            if (stops()) return true
            pause(LOOK_EVERY_MS)
        }
        return stops()
    }

    companion object {
        const val LOOK_EVERY_MS = 500L
        const val SETTLE_MS = 3_000L
    }
}
