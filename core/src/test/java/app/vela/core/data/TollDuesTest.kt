package app.vela.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime

class TollDuesTest {
    private val a13 = OpenToll("A13", "https://www.sanef.com/")
    private fun ms(t: String) = ZonedDateTime.parse("$t+01:00[Europe/Paris]").toInstant().toEpochMilli()
    private fun remind(t: String) = java.time.Instant.ofEpochMilli(TollDues.remindAt(TollDue("A13", "x", ms(t)), France.PARIS)).atZone(France.PARIS).toLocalDateTime().toString()

    @Test fun `a second drive on the same road keeps the first time`() {
        val one = TollDues.add(emptyList(), a13, 1_000)
        assertEquals(one, TollDues.add(one, a13, 90_000))
        assertEquals(2, TollDues.add(one, OpenToll("A14", a13.paySite), 90_000).size)
    }

    @Test fun `the reminder comes 48 hours later and by day`() {
        assertEquals("2027-01-07T14:05", remind("2027-01-05T14:05:00"))
        assertEquals("2027-01-07T09:00", remind("2027-01-05T02:30:00"))
        assertEquals("2027-01-08T09:00", remind("2027-01-05T23:10:00"))
    }

    @Test fun `every reminder leaves time to pay`() {
        for (h in 0..23) {
            val due = TollDue("A13", "x", ms("2027-01-05T%02d:59:00".format(h)))
            assertTrue(due.untilMs - TollDues.remindAt(due, France.PARIS) >= 12 * 3_600_000L)
        }
    }

    @Test fun `late after 72 hours`() {
        val due = TollDue("A13", "x", 0)
        assertFalse(due.lateAt(72 * 3_600_000L - 1))
        assertTrue(due.lateAt(72 * 3_600_000L))
    }

    @Test fun `what is kept reads back, and a broken line is dropped`() {
        val dues = listOf(TollDue("A13", "https://www.sanef.com/", 5), TollDue("A79", "https://paiement.aliae.com/fr/", 6))
        assertEquals(dues, TollDues.read(TollDues.write(dues)))
        assertEquals(emptyList<TollDue>(), TollDues.read("A13\tx"))
        assertEquals(emptyList<TollDue>(), TollDues.read(null))
    }
}
