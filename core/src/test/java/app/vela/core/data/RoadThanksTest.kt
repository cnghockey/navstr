package app.vela.core.data

import app.vela.core.model.LatLng
import app.vela.core.nostr.Hex
import app.vela.core.nostr.NostrEvent
import app.vela.core.nostr.Schnorr
import org.junit.Assert.assertEquals
import org.junit.Test

class RoadThanksTest {
    private val now = 1_800_000_000L

    @Test
    fun onlyAnotherDriversLastWordCounts() {
        fun own(id: String) = RoadReport(id, "me", RoadReportType.POLICE, LatLng(38.5449, -121.7405), now - 600, now + 86_400)
        fun vote(on: String, by: String, still: Boolean, at: Long = now - 60) = RoadVote("$on$by$at", by, on, still, at)
        val votes = listOf(
            vote("yes", "ann", true), vote("yes", "bob", true), vote("yes", "me", true), vote("yes", "cat", false),
            vote("mine", "me", true), vote("gone", "ann", false),
            vote("changed", "ann", true, now - 120), vote("changed", "ann", false),
            vote("early", "ann", true, now - 700),
        )
        val own = listOf("yes", "mine", "gone", "changed", "early", "quiet").map(::own)
        assertEquals(listOf("yes" to setOf("ann", "bob")), RoadThanks.helped(own, votes, now).map { it.report.id to it.by })
    }

    @Test
    fun onlyAReceiptSignedByTheDriversOwnProviderIsSats() {
        val provider = ByteArray(32) { 7 }
        val forger = ByteArray(32) { 9 }
        fun key(secret: ByteArray) = Hex.encode(Schnorr.publicKey(secret)!!)
        fun receipt(signedBy: ByteArray, on: String, invoice: String, from: String) = NostrEvent.signed(
            signedBy, now, RoadWeek.KIND_RECEIPT, listOf(listOf("e", on), listOf("bolt11", invoice), listOf("description", """{"pubkey":"$from"}""")), "",
        )!!
        val zap = RoadWeekTest.invoice("210n", 1) // 21 sats
        val good = receipt(provider, "a", zap, "ann")
        val receipts = listOf(
            good, good.copy(id = "copy"), // the same event with another id does not verify
            receipt(provider, "a", RoadWeekTest.invoice("420n", 2), "bob"),
            receipt(provider, "b", zap, "ann"), // the same invoice again
            receipt(forger, "a", RoadWeekTest.invoice("20m", 3), "ann"),
            receipt(provider, "a", RoadWeekTest.invoice("210n", 4), "me"), // the driver's own test
            receipt(provider, "else", RoadWeekTest.invoice("210n", 5), "ann"),
        )
        assertEquals(63L, RoadThanks.sats(receipts, setOf("a", "b"), "me", key(provider)))
        assertEquals(0L, RoadThanks.sats(receipts, setOf("a", "b"), "me", "nobody"))
    }
}
