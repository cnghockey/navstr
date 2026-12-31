package app.vela.core.data

import app.vela.core.nostr.Bolt11
import app.vela.core.nostr.Hex
import app.vela.core.nostr.NostrEvent
import app.vela.core.nostr.NostrRelays
import okhttp3.OkHttpClient
import java.util.concurrent.atomic.AtomicInteger

/**
 * What all drivers together did in the last seven days: how many road reports, and how many sats
 * in zaps for them. It is counted from what the public relays hold and it names nobody. The
 * question has no place in it, so a relay learns nothing about where the driver is. It is a number
 * to cheer about, not a proven one: anyone can send a report or write a zap receipt.
 */
object RoadWeek {
    const val SPAN_S = 7 * 86_400L

    /** Under this many reports the total is not shown. */
    const val SHOW_FROM = 21

    /** One key counts for at most this many reports. On 2026-12-26 one key had sent 236 of the 243
     *  reports of the last 30 days. */
    const val MAX_PER_KEY = 50

    /** A zap of more than this is left out: the settings take no more. */
    const val MAX_ZAP_MSAT = RoadZaps.MAX_SATS * 1_000L

    const val KIND_RECEIPT = 9735

    data class Total(val reports: Int, val sats: Long)

    /** The ids of the reports in [events]: the ones a relay still holds, and the ones their drivers
     *  asked to delete, which NavSTR does as soon as a report stops showing. */
    fun reportIds(events: List<NostrEvent>): Set<String> =
        events.flatMap { e ->
            when {
                RoadReports.parseReport(e) != null -> listOf(e.pubkey to e.id)
                e.kind == RoadReportCleanup.KIND_DELETE -> e.tags.filter { it.size >= 2 && it[0] == "e" }.map { e.pubkey to it[1] }
                else -> emptyList()
            }
        }.groupBy({ it.first }, { it.second }).values.flatMap { it.distinct().take(MAX_PER_KEY) }.toSet()

    /** The sats [receipts] say were zapped to the reports [ids], each invoice once. */
    fun sats(receipts: List<NostrEvent>, ids: Set<String>): Long =
        receipts.filter { it.kind == KIND_RECEIPT && it.tag("e") in ids }
            .mapNotNull { it.tag("bolt11")?.let(Bolt11::parse) }
            .distinctBy { Hex.encode(it.paymentHash) }
            .sumOf { i -> i.amountMsat?.takeIf { it <= MAX_ZAP_MSAT } ?: 0L } / 1000

    /** Blocking: the total at [now], or null when no relay answered. Zaps are only asked for when
     *  there are enough reports to show one. */
    fun fetch(http: OkHttpClient, relays: List<String>, now: Long): Total? {
        val since = now - SPAN_S
        val answered = AtomicInteger(0)
        val events = NostrRelays.fetch(
            http, relays,
            listOf(NostrRelays.sinceFilter(RoadReports.KIND_REPORT, since)) +
                NostrRelays.filters(RoadReportCleanup.KIND_DELETE, "k", listOf(RoadReports.KIND_REPORT.toString()), since),
            answered = answered,
        )
        if (answered.get() == 0) return null
        val ids = reportIds(events)
        if (ids.size < SHOW_FROM) return Total(ids.size, 0)
        return Total(ids.size, sats(NostrRelays.fetchTagged(http, relays, KIND_RECEIPT, "e", ids.toList(), since), ids))
    }
}
