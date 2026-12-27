package app.vela.core.data

/**
 * The badges a driver earns with road reports. They are counted on the phone and sent to nobody: a
 * public ranking would need one name for all the places a driver reported.
 */
object RoadBadges {
    /** [goal] is how many it takes: reports for [GENESIS], zaps for [PIZZA], and for the other two
     *  the driver's own reports that another driver confirmed, so false reports earn nothing. */
    enum class Badge(val goal: Int) { GENESIS(1), PIZZA(1), TWENTY_ONE(21), FULL_NODE(100) }

    /** The confirmed reports kept by id, so none counts twice. A relay holds a report 30 days. */
    const val KEEP_IDS = 500

    data class Tally(val reports: Int = 0, val zaps: Int = 0, val confirmed: Int = 0, val ids: List<String> = emptyList()) {
        fun have(b: Badge): Int = when (b) {
            Badge.GENESIS -> reports
            Badge.PIZZA -> zaps
            Badge.TWENTY_ONE, Badge.FULL_NODE -> confirmed
        }

        val earned: List<Badge> get() = Badge.entries.filter { have(it) >= it.goal }

        /** This tally with the reports [found] confirmed, each counted once. */
        fun confirm(found: List<String>): Tally {
            val new = found.distinct() - ids.toSet()
            return copy(confirmed = confirmed + new.size, ids = (ids + new).takeLast(KEEP_IDS))
        }

        fun encode(): String = "$reports;$zaps;$confirmed;" + ids.joinToString(",")

        companion object {
            fun decode(s: String?): Tally {
                val p = s?.trim()?.split(';')?.takeIf { it.size == 4 } ?: return Tally()
                fun n(i: Int) = p[i].toIntOrNull()?.coerceAtLeast(0) ?: 0
                return Tally(n(0), n(1), n(2), p[3].split(',').filter { it.isNotEmpty() })
            }
        }
    }

    /** The ids of [own] reports that another driver said were still there. */
    fun confirmed(own: List<RoadReport>, votes: List<RoadVote>, now: Long): List<String> =
        own.filter { r -> RoadReports.admissible(r, votes, now).any { it.stillThere && it.pubkey != r.pubkey } }.map { it.id }
}
