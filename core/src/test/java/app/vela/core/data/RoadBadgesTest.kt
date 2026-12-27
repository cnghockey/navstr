package app.vela.core.data

import app.vela.core.data.RoadBadges.Badge
import app.vela.core.data.RoadBadges.Tally
import app.vela.core.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Test

class RoadBadgesTest {
    private val now = 1_800_000_000L

    @Test
    fun aBadgeIsEarnedAtItsGoalAndNotBefore() {
        assertEquals(emptyList<Badge>(), Tally().earned)
        assertEquals(listOf(Badge.GENESIS, Badge.PIZZA), Tally(reports = 1, zaps = 1, confirmed = 20).earned)
        assertEquals(listOf(Badge.TWENTY_ONE), Tally(confirmed = 99).earned)
        assertEquals(listOf(Badge.TWENTY_ONE, Badge.FULL_NODE), Tally(confirmed = 100).earned)
    }

    @Test
    fun aConfirmedReportCountsOnceHoweverOftenItIsSeen() {
        val t = Tally().confirm(listOf("a", "b", "a")).confirm(listOf("b", "c"))
        assertEquals(3, t.confirmed)
        assertEquals(listOf("a", "b", "c"), t.ids)
        val many = Tally().confirm((1..600).map { "r$it" })
        assertEquals(600, many.confirmed)
        assertEquals(RoadBadges.KEEP_IDS, many.ids.size)
        assertEquals(600, many.confirm(listOf("r600")).confirmed)
    }

    @Test
    fun theTallySurvivesTheFileAndABrokenFileIsAnEmptyOne() {
        val t = Tally(4, 2, 2, listOf("a", "b"))
        assertEquals(t, Tally.decode(t.encode()))
        assertEquals(Tally(), Tally.decode(Tally().encode()))
        for (bad in listOf(null, "", "1;2", "x;y;z;")) assertEquals(Tally(), Tally.decode(bad))
    }

    @Test
    fun onlyAnotherDriversYesConfirmsAReport() {
        fun own(id: String) = RoadReport(id, "me", RoadReportType.POLICE, LatLng(38.5449, -121.7405), now - 600, now + 86_400)
        fun vote(on: String, by: String, still: Boolean, at: Long = now - 60) = RoadVote("$on$by$at", by, on, still, at)
        val votes = listOf(
            vote("yes", "driver", true), vote("mine", "me", true), vote("gone", "driver", false),
            // Their last word is what counts.
            vote("changed", "driver", true, now - 120), vote("changed", "driver", false),
            vote("early", "driver", true, now - 700),
        )
        val own = listOf("yes", "mine", "gone", "changed", "early", "quiet").map(::own)
        assertEquals(listOf("yes"), RoadBadges.confirmed(own, votes, now))
    }
}
