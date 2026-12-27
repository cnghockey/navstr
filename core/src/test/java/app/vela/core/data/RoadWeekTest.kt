package app.vela.core.data

import app.vela.core.model.LatLng
import app.vela.core.nostr.Bolt11
import app.vela.core.nostr.NostrEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class RoadWeekTest {
    private val now = 1_800_000_000L
    private fun event(id: String, by: String, kind: Int, tags: List<List<String>>) = NostrEvent(id, by, now, kind, tags, "", "")
    private fun report(id: String, by: String) =
        event(id, by, RoadReports.KIND_REPORT, RoadReports.reportTags(RoadReportType.POLICE, LatLng(38.5449, -121.7405), now))
    private fun deletion(by: String, ids: List<String>) = event("d$by", by, RoadReportCleanup.KIND_DELETE, RoadReportCleanup.deleteTags(ids))

    @Test
    fun aDeletedReportStillCountsAndNoReportCountsTwice() {
        val seen = listOf(report("a", "ann"), report("b", "bob"), deletion("ann", listOf("a", "c")), event("v", "bob", RoadReports.KIND_VOTE, RoadReports.voteTags("z", true)))
        assertEquals(setOf("a", "b", "c"), RoadWeek.reportIds(seen))
    }

    @Test
    fun oneKeyCannotFillTheWeek() {
        val seen = (1..200).map { report("r$it", "robot") } + deletion("robot", (300..400).map { "r$it" }) + report("a", "ann")
        assertEquals(RoadWeek.MAX_PER_KEY + 1, RoadWeek.reportIds(seen).size)
    }

    @Test
    fun theSatsAreTheInvoicesOfZapsToThoseReports() {
        fun receipt(on: String, invoice: String) = event("z$on$invoice", "mint", RoadWeek.KIND_RECEIPT, listOf(listOf("e", on), listOf("bolt11", invoice)))
        val zap = invoice("210n", 1) // 21 sats
        assertEquals(21_000L, Bolt11.parse(zap)!!.amountMsat)
        val receipts = listOf(
            receipt("a", zap), receipt("a", zap), // one invoice, sent by two relays with two ids
            receipt("b", invoice("2100n", 2)), // 210 sats
            receipt("else", invoice("210n", 3)), receipt("a", invoice("20m", 4)), receipt("a", invoice("", 5)), receipt("a", "lnbc1"),
        )
        assertEquals(231L, RoadWeek.sats(receipts, setOf("a", "b")))
    }

    companion object {
        /** An invoice for [amount] (BOLT 11's notation) with a payment hash of [fill], a secret, an
         *  empty signature and a right checksum: what [Bolt11] reads. */
        fun invoice(amount: String, fill: Int): String {
            val hrp = "lnbc$amount"
            val field = List(51) { fill } + 16
            val data = List(7) { 0 } + listOf(1, 1, 20) + field + listOf(16, 1, 20) + field + List(104) { 0 }
            fun polymod(v: List<Int>): Int {
                val gen = intArrayOf(0x3b6a57b2, 0x26508e6d, 0x1ea119fa, 0x3d4233dd, 0x2a1462b3)
                var c = 1
                for (x in v) { val top = c ushr 25; c = ((c and 0x1ffffff) shl 5) xor x; for (i in 0..4) if ((top shr i) and 1 == 1) c = c xor gen[i] }
                return c
            }
            val sum = polymod(hrp.map { it.code shr 5 } + 0 + hrp.map { it.code and 31 } + data + List(6) { 0 }) xor 1
            val words = data + (0..5).map { (sum shr (5 * (5 - it))) and 31 }
            return hrp + "1" + words.map { "qpzry9x8gf2tvdw0s3jn54khce6mua7l"[it] }.joinToString("")
        }
    }
}
