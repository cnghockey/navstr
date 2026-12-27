package app.vela.core.data

import app.vela.core.nostr.Bolt11
import app.vela.core.nostr.Hex
import app.vela.core.nostr.NostrEvent
import app.vela.core.nostr.NostrRelays
import app.vela.core.nostr.Zap
import okhttp3.OkHttpClient

/**
 * What other drivers made of this driver's own road reports: how many said a report was still
 * there, and the sats they zapped for it. Only another key's word counts, and only a zap receipt
 * the driver's own Lightning provider signed, since anybody can write one.
 */
object RoadThanks {
    /** The driver's own [report], and the keys of the other drivers who said it was still there. */
    data class Helped(val report: RoadReport, val by: Set<String>)

    data class Thanks(val helped: List<Helped>, val sats: Long)

    /** The [own] reports another driver's latest vote says were still there. */
    fun helped(own: List<RoadReport>, votes: List<RoadVote>, now: Long): List<Helped> =
        own.map { r -> Helped(r, RoadReports.admissible(r, votes, now).filter { it.stillThere && it.pubkey != r.pubkey }.map { it.pubkey }.toSet()) }
            .filter { it.by.isNotEmpty() }

    /** The sats zapped to the reports [ids] by others than [me], as [receipts] signed by
     *  [provider] say, each invoice once. */
    fun sats(receipts: List<NostrEvent>, ids: Set<String>, me: String, provider: String): Long =
        receipts.filter { it.kind == RoadWeek.KIND_RECEIPT && it.pubkey == provider && it.tag("e") in ids && Zap.sender(it) != me && NostrEvent.verify(it) }
            .mapNotNull { it.tag("bolt11")?.let(Bolt11::parse) }
            .distinctBy { Hex.encode(it.paymentHash) }
            .sumOf { it.amountMsat ?: 0L } / 1000

    /**
     * Blocking: ask [relays] what became of the reports [secret] signed. The zaps are those since
     * [since], to the driver's Lightning [address]; none are looked for when it is null. Null when
     * no relay answered.
     */
    fun check(http: OkHttpClient, relays: List<String>, secret: ByteArray, address: String?, since: Long, now: Long): Thanks? {
        val (me, held, own) = RoadReportCleanup.own(http, relays, secret) ?: return null
        if (held.answered == 0) return null
        if (own.isEmpty()) return Thanks(emptyList(), 0)
        val ids = own.map { it.id }
        val seen = NostrRelays.fetch(
            http, relays,
            NostrRelays.filters(RoadReports.KIND_VOTE, "e", ids) + if (address == null) emptyList() else NostrRelays.filters(RoadWeek.KIND_RECEIPT, "e", ids, since),
        )
        val votes = seen.mapNotNull { e -> RoadReports.parseVote(e)?.takeIf { NostrEvent.verify(e) } }
        // The provider is asked for its key only when there is a receipt to check.
        val receipts = seen.filter { it.kind == RoadWeek.KIND_RECEIPT }
        val provider = if (address == null || receipts.isEmpty()) null else Zap.receiptKey(http, address)
        return Thanks(helped(own, votes, now), if (provider == null) 0L else sats(receipts, ids.toSet(), me, provider))
    }
}
