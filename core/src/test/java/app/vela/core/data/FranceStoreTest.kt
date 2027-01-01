package app.vela.core.data

import app.vela.core.model.LatLng
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** The France file the app carries against a stand-in for the site with a newer one. */
class FranceStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val carried = File("../app/src/main/assets/france.json").readText()
    private val made = France.parse(carried)!!.made

    /** A later file, in which the A13 is free. */
    private val later = carried.replace("\"made\":\"$made\"", "\"made\":\"2099-01-01\"").replace("[\"A13\",", "[\"A0\",")
    private val onA13 = listOf(LatLng(49.3690, 0.8110), LatLng(49.36642, 0.81814), LatLng(49.3640, 0.8250))

    private var online: String? = carried
    private var sha: String? = null // another one than the file's own
    private val asked = mutableListOf<String>()
    private var clock = 1_800_000_000_000L
    private lateinit var dir: File
    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val name = chain.request().url.pathSegments.last().also { asked += it }
        val file = online ?: throw IOException("no network")
        val body = if (name == "france-1-manifest.json") """{"fileSha256":"${sha ?: sha256(file)}"}""" else file
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body.toResponseBody("application/json".toMediaType())).build()
    }.build()

    private fun sha256(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun store(bundled: String = carried) = FranceStore({ dir }, client, { bundled }, "https://example.org", { clock })
    private fun FranceStore.a13() = runBlocking { get()!!.openTolls(onA13).isNotEmpty() }
    private fun FranceStore.look() = runBlocking { refresh() }

    @Before fun folder() { dir = File(tmp.root, "france") }

    @Test fun `the file the app carries needs no network, and is not downloaded again`() {
        val s = store()
        assertTrue(s.a13())
        assertEquals(emptyList<String>(), asked)
        assertFalse(s.look())
        assertEquals(listOf("france-1-manifest.json"), asked)
        clock += FranceStore.CHECK_EVERY_MS - 1
        assertFalse(s.look())
        assertEquals("once a week", 1, asked.size)
    }

    @Test fun `a newer file is used at once, and after the app starts again`() {
        val s = store()
        assertTrue(s.a13())
        online = later
        assertTrue(s.look())
        assertFalse(s.a13())
        online = null
        assertFalse(store().a13())
    }

    @Test fun `an update of the app with a still newer file wins`() {
        online = later
        assertTrue(store().look())
        assertTrue(store(carried.replace(made, "2099-06-01")).a13())
    }

    @Test fun `a file that is broken, cut or older changes nothing`() {
        val s = store()
        for (bad in listOf("<html>", later.dropLast(900), later.replace("\"zones\":[{", "\"zones\":[],\"was\":[{"), later.replace("2099-01-01", "2020-01-01"))) {
            online = bad
            assertFalse(bad.take(40), s.look())
            assertTrue(s.a13())
            assertTrue(store().a13())
            clock += FranceStore.RETRY_AFTER_MS
        }
        online = later
        sha = "0".repeat(64)
        assertFalse("another file than the manifest says", s.look())
        sha = null
        assertFalse("not again within the hour", s.look())
        clock += FranceStore.RETRY_AFTER_MS
        assertTrue(s.look())
    }

    @Test fun `no network changes nothing`() {
        online = null
        val s = store()
        assertFalse(s.look())
        assertTrue(s.a13())
    }
}
