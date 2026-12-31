package app.vela.net

import java.util.concurrent.TimeUnit
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient

/**
 * This client for a whole file: a region, a voice, a new version. The call has no time limit, since
 * the shared client's 12 s would cut a large body, and a stalled read still ends after 60 s.
 *
 * Every file opens a connection of its own, and none is kept. The shared client keeps one open for
 * 5 minutes, and Android leaves mobile data up when Wi-Fi comes: a file asked for at home then came
 * over the connection from the road, on mobile data (SPEC 7.4).
 */
fun OkHttpClient.forWholeFiles(): OkHttpClient = newBuilder()
    .callTimeout(0, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
    .build()
