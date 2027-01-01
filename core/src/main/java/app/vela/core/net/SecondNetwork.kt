package app.vela.core.net

import app.vela.core.data.OpenServiceDials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.io.IOException

/**
 * The open routers over mobile data while the phone still holds on to the Wi-Fi it is driving away
 * from (`LeavingWifi` in `:app`, SPEC 2, Leaving Wi-Fi). Only they: a map tile, a file or a list of road works
 * waits for the phone itself, so this can never carry a download.
 */
object SecondNetwork {
    /** A client on the other network, null while requests stay on the phone's own (set by the app; any thread). */
    @Volatile var client: () -> OkHttpClient? = { null }

    /** A router gave no answer on the phone's own network (set by the app; any thread). */
    @Volatile var onSilent: () -> Unit = {}

    private fun router(host: String): Boolean =
        listOf(OpenServiceDials.valhallaBase(), OpenServiceDials.osrmBase()).any { it.toHttpUrlOrNull()?.host == host }

    val hook = Interceptor { chain ->
        val request = chain.request()
        if (!router(request.url.host)) return@Interceptor chain.proceed(request)
        client()?.let { return@Interceptor it.newCall(request).execute() }
        try {
            chain.proceed(request)
        } catch (e: IOException) {
            // A call that ran out of time reads as canceled too, and says "timeout" only further out.
            onSilent()
            throw e
        }
    }

    /** Tests: back to the start. */
    internal fun reset() { client = { null }; onSilent = {} }
}
