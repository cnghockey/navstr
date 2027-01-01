package app.vela.core.net

import app.vela.core.di.CoreModule
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

/** What may use mobile data while the phone is still on Wi-Fi: the open routers, and nothing else. */
class SecondNetworkTest {
    private fun network(name: String) = Interceptor { c ->
        if (name == "dead") throw IOException("no answer")
        Response.Builder().request(c.request()).protocol(Protocol.HTTP_1_1).code(200).message(name).body("".toResponseBody(null)).build()
    }
    private val mobile = OkHttpClient.Builder().addInterceptor(network("mobile")).build()

    /** The app's own client, with [name] where its network would be. */
    private fun ask(url: String, name: String = "wifi"): String =
        CoreModule.okHttpClient().newBuilder().addInterceptor(network(name)).build()
            .newCall(Request.Builder().url(url).build()).execute().use { it.message }

    @After fun end() = SecondNetwork.reset()

    @Test fun `only the routers go over mobile data`() {
        assertEquals("wifi", ask(ROUTE))
        SecondNetwork.client = { mobile }
        assertEquals("mobile", ask(ROUTE))
        assertEquals("mobile", ask("https://routing.openstreetmap.de/routed-car/route/v1/driving/1,2;3,4"))
        for (other in listOf(
            "https://github.com/PimpinPumpkin/Vela/releases/download/places/wyoming.pmtiles",
            "https://tiles.openfreemap.org/planet/1/2/3.pbf",
            "https://cnghockey.github.io/road-data/ontario.json",
            "https://tile.openstreetmap.de/1/2/3.png",
        )) assertEquals(other, "wifi", ask(other))
    }

    @Test fun `a router that does not answer is told, another site is not`() {
        var told = 0
        SecondNetwork.onSilent = { told++ }
        assertThrows(IOException::class.java) { ask(ROUTE, "dead") }
        assertEquals(1, told)
        assertThrows(IOException::class.java) { ask("https://github.com/a.pmtiles", "dead") }
        assertEquals(1, told)
    }

    private companion object { const val ROUTE = "https://valhalla1.openstreetmap.de/route?json=1" }
}
