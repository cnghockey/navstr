package app.vela.ui

import app.vela.ui.map.shortNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The short form of the release notes that "What's new" opens with. */
class ReleaseNotesTest {
    private val own = """
        **NavSTR 1.0.5. Ready for a drive in France.**

        New in this version:

        - **The toll you forget to pay.** On the A13 there is no barrier.
        - **"My vehicle", in Settings > Driving:** car, motorcycle, van or RV.
        - A small fix.
        - **Gas prices in France and Quebec,** with your fuel first.

        In 1.0.4, on December 31, send the amount you want:

        - **Type your own zap.** Settings > Zaps.
    """.trimIndent()
    private val short = "\u2022 The toll you forget to pay\n\u2022 \"My vehicle\", in Settings > Driving\n\u2022 Gas prices in France and Quebec"

    private val full = "\u2022 The toll you forget to pay. On the A13 there is no barrier.\n\u2022 \"My vehicle\", in Settings > Driving: car, motorcycle, van or RV.\n" +
        "\u2022 A small fix.\n\u2022 Gas prices in France and Quebec, with your fuel first."

    @Test fun `each item's opening, of this release alone, and its whole list`() {
        assertEquals(short, shortNotes(own)!!.brief)
        assertEquals(full, shortNotes(own)!!.full)
    }

    @Test fun `the notes of several releases keep each one's list, under its version`() {
        val both = shortNotes("1.0.6\n\n- **Short notes.** Tap for more.\n\n1.0.5\n\n$own")!!
        assertEquals("1.0.6\n\u2022 Short notes\n1.0.5\n$short", both.brief)
        assertEquals("1.0.6\n\u2022 Short notes. Tap for more.\n1.0.5\n$full", both.full)
    }

    @Test fun `a list of commits has no short form`() {
        assertNull(shortNotes("Nightly build.\n\n- Fix the bubble (#12)\n- Another fix"))
        assertNull(shortNotes(""))
    }
}
