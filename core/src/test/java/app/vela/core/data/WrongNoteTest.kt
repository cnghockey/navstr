package app.vela.core.data

import app.vela.core.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WrongNoteTest {
    private val note = WrongNote(1_800_000_000_000, LatLng(48.85837, 2.29448), linkedMapOf("turn" to "Turn left onto Quai Branly", "limit" to "50"))

    @Test fun `with the place off nothing says where`() {
        val lines = note.lines(WrongKind.TURN, "", withPlace = false, app = "1.0.5 (47)", language = "fr")
        assertEquals(listOf("kind", "time", "app", "language"), lines.map { it.first })
        val json = WrongNote.json(lines)
        assertFalse(json.contains("48.8") || json.contains("Branly") || json.contains("limit"))
    }

    @Test fun `with the place on it has the position and what the screen said`() {
        val lines = note.lines(WrongKind.SPEED_LIMIT, " It is 30 ", withPlace = true, app = "x", language = "en").toMap()
        assertEquals("48.85837, 2.29448", lines["place"])
        assertEquals("50", lines["limit"])
        assertEquals("It is 30", lines["text"])
        assertEquals("speed_limit", lines["kind"])
    }

    @Test fun `quotes and new lines in the driver's words keep the note whole`() {
        val json = WrongNote.json(note.lines(WrongKind.OTHER, "a \"b\"\nc", withPlace = false, app = "x", language = "en"))
        assertTrue(json.contains("a \\\"b\\\"\\nc"))
    }

    @Test fun `two taps in a row are one note, and the oldest go first`() {
        val one = WrongNote.add(emptyList(), note)
        assertEquals(1, WrongNote.add(one, note.copy(atMs = note.atMs + 3_000)).size)
        val many = (1..30).fold(emptyList<WrongNote>()) { l, i -> WrongNote.add(l, note.copy(atMs = i * 60_000L)) }
        assertEquals(20, many.size)
        assertEquals(30 * 60_000L, many.last().atMs)
    }

    @Test fun `what is kept reads back`() {
        val all = listOf(note, WrongNote(5, null, emptyMap(), WrongKind.PLACE), note.copy(atMs = 9, shown = mapOf("place_name" to "Tab\there")))
        val back = WrongNote.read(WrongNote.write(all))
        assertEquals(all.take(2), back.take(2))
        assertEquals("Tab here", back[2].shown["place_name"])
        assertEquals(emptyList<WrongNote>(), WrongNote.read("junk\n\nx\ty"))
        assertEquals(emptyList<WrongNote>(), WrongNote.read(null))
    }
}
