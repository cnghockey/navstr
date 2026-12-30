package app.vela.ui.settings

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

/** What a switch says under its name before a tap: one whole sentence. */
class FirstSentenceTest {
    @Test fun `the first of two sentences`() {
        assertEquals("Shows the next speed limit.", firstSentence("Shows the next speed limit. It is off at first.", Locale.US))
    }

    @Test fun `one sentence stays whole`() {
        assertEquals("Off, the car screen shows the posted limit alone.", firstSentence("Off, the car screen shows the posted limit alone.", Locale.US))
        assertEquals("No full stop at the end", firstSentence("No full stop at the end", Locale.US))
        assertEquals("", firstSentence("", Locale.US))
    }

    @Test fun `a short form or a number does not end it`() {
        assertEquals("Set it per travel mode (e.g. on for cycling).", firstSentence("Set it per travel mode (e.g. on for cycling). A buzz is short.", Locale.US))
        assertEquals("1.00x is normal.", firstSentence("1.00x is normal. Tap to change it.", Locale.US))
    }

    @Test fun `French and Japanese`() {
        assertEquals("Annonce les travaux et les fermetures.", firstSentence("Annonce les travaux et les fermetures. Rien n'est envoyé.", Locale.FRENCH))
        assertEquals("次の制限速度を表示します。", firstSentence("次の制限速度を表示します。最初はオフです。", Locale.JAPANESE))
    }
}
