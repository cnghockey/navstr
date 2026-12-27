package app.vela.core.data

import app.vela.core.model.LatLng
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BitcoinPlaceStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val asked = mutableListOf<HttpUrl>()
    private var code = 200
    private var body = "[]"
    private var now = 1_800_000_000_000L
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        asked += chain.request().url
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }.build()

    private fun store() = BitcoinPlaceStore({ tmp.root }, http, "https://btcmap.test/v4/places") { now }
    private fun BitcoinPlaceStore.names() = current?.let { l -> (0 until l.size).map { l.place(it).name } }

    private val first = """[
        {"id":1,"lat":38.54,"lon":-121.74,"name":"Cafe","updated_at":"2026-12-01T00:00:00.000Z","verified_at":"2026-11-30","osm:amenity":"cafe","osm:payment:lightning":"yes","unknown":[1]},
        {"id":2,"lat":38.55,"lon":-121.75,"name":"Books","updated_at":"2026-12-05T00:00:00.000Z","osm:shop":"books"}]"""

    @Test fun `the phone has no list until somebody asks for one`() = runBlocking {
        assertNull(store().load())
        assertTrue(asked.isEmpty())
    }

    @Test fun `the first list is whole, says nothing about the user and stays on the phone`() = runBlocking {
        body = first
        val s = store()
        assertTrue(s.refresh())
        assertEquals(listOf("Cafe", "Books"), s.names())
        assertEquals(setOf("fields"), asked.single().queryParameterNames)
        // A new process reads the file and asks nothing for a week.
        val again = store()
        assertEquals(2, again.load()?.size)
        assertFalse(again.refresh())
        assertEquals(1, asked.size)
        assertEquals(listOf("Cafe", "Books"), BitcoinPlaces.near(again.current!!, LatLng(38.54, -121.74), BitcoinPlaces.Ask.PLACES).map { it.name })
    }

    @Test fun `a week later only the changes are asked for`() = runBlocking {
        body = first
        store().refresh()
        now += BitcoinPlaceStore.CHECK_EVERY_MS
        body = """[
            {"id":1,"name":"Cafe","updated_at":"2026-12-09T00:00:00.000Z","deleted_at":"2026-12-09T00:00:00.000Z"},
            {"id":2,"lat":38.55,"lon":-121.75,"name":"Used Books","updated_at":"2026-12-08T00:00:00.000Z"},
            {"id":3,"lat":38.56,"lon":-121.76,"name":"Bakery","updated_at":"2026-12-07T00:00:00.000Z"}]"""
        val s = store()
        assertTrue(s.refresh())
        assertEquals("2026-12-05T00:00:00.000Z", asked.last().queryParameter("updated_since"))
        assertEquals("true", asked.last().queryParameter("include_deleted"))
        assertEquals(listOf("Used Books", "Bakery"), s.names())
        // The next one starts at the newest change seen, a deleted place's included.
        now += BitcoinPlaceStore.CHECK_EVERY_MS
        body = "[]"
        assertFalse(store().refresh())
        assertEquals("2026-12-09T00:00:00.000Z", asked.last().queryParameter("updated_since"))
        assertEquals(2, store().load()?.size)
    }

    @Test fun `a failure keeps the list and is not tried again at once`() = runBlocking {
        body = first
        store().refresh()
        now += BitcoinPlaceStore.CHECK_EVERY_MS
        val s = store()
        body = first.dropLast(40) // cut off on the way
        assertFalse(s.refresh())
        assertEquals(2, s.current?.size)
        assertEquals(2, store().load()?.size)
        val before = asked.size
        assertFalse(s.refresh())
        assertEquals(before, asked.size)
        now += BitcoinPlaceStore.RETRY_AFTER_MS
        body = "[]"
        s.refresh()
        assertEquals(before + 1, asked.size)
    }

    @Test fun `an empty or refused first answer is no list`() = runBlocking {
        val s = store()
        assertFalse(s.refresh())
        assertNull(s.current)
        code = 503; body = first
        assertFalse(s.refresh())
        assertNull(s.load())
        // Somebody is waiting for it, so the next try is not held back.
        code = 200
        assertTrue(s.refresh())
        assertEquals(2, s.current?.size)
    }
}
