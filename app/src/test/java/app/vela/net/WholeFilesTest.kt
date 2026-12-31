package app.vela.net

import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** A whole file never comes over a connection that was open before (SPEC 7.4). */
class WholeFilesTest {
    /** Answers each request with the number of the connection it came on, and keeps them all open. */
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val url = "http://127.0.0.1:${server.localPort}/"
    init {
        thread(isDaemon = true) {
            var number = 0
            while (true) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                val mine = ++number
                thread(isDaemon = true) {
                    runCatching {
                        val lines = socket.getInputStream().bufferedReader()
                        while (true) {
                            var line = lines.readLine() ?: break
                            while (line.isNotEmpty()) line = lines.readLine() ?: break
                            socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 1\r\n\r\n$mine".toByteArray())
                        }
                    }
                }
            }
        }
    }

    @After fun close() = server.close()

    private fun OkHttpClient.connection() = newCall(Request.Builder().url(url).build()).execute().use { it.body!!.string().toInt() }

    @Test fun everyFileOpensAConnectionOfItsOwn() {
        val shared = OkHttpClient()
        assertEquals("the shared client uses its open connection again", listOf(1, 1), List(2) { shared.connection() })
        val files = shared.forWholeFiles()
        assertEquals(listOf(2, 3), List(2) { files.connection() })
        assertEquals("and the shared one keeps its own", 1, shared.connection())
    }

    /** A client without a time limit is one for whole files. One made by hand would share the open connections. */
    @Test fun noStoreMakesItsOwn() {
        val byHand = Regex("""\w\.newBuilder\(\)\s*\.callTimeout\(0,""")
        val found = File("src/main/java").walk().filter { it.extension == "kt" && byHand.containsMatchIn(it.readText()) }
        assertEquals(emptyList<String>(), found.map { it.name }.toList())
    }
}
