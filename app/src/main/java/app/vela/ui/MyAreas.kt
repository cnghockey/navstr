package app.vela.ui

import android.content.Context
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import app.vela.core.data.FeedLook
import app.vela.core.data.MyArea
import app.vela.core.data.RoadEventSources
import app.vela.core.nostr.Hex
import app.vela.core.nostr.NostrEvent
import app.vela.core.nostr.NostrRelays
import app.vela.core.nostr.Schnorr
import app.vela.data.PlacesFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.security.SecureRandom

/**
 * The places the driver added on this phone (Settings > Navigation > Add my area). A link can have the
 * driver's own key in it, so they are in the app's no-backup folder.
 */
object MyAreas {
    val all = mutableStateOf<List<MyArea>>(emptyList())

    private var http: OkHttpClient? = null

    private fun file(c: Context) = File(c.noBackupFilesDir, "my_areas.json")

    fun init(context: Context, http: OkHttpClient) {
        this.http = http
        all.value = MyArea.read(runCatching { file(context).takeIf { it.exists() }?.readText() }.getOrNull())
    }

    /** A second one with the same link takes the place of the first. */
    fun add(context: Context, m: MyArea) = keep(context, all.value.filter { it.link != m.link } + m)

    /** What is behind a link the driver pasted. */
    internal suspend fun look(typed: String): FeedLook.Answer = withContext(Dispatchers.IO) {
        val url = FeedLook.link(typed) ?: return@withContext FeedLook.Answer(null, FeedLook.Problem.NOT_A_LINK)
        http?.let { FeedLook.look(it, url) } ?: FeedLook.Answer(null, FeedLook.Problem.NO_ANSWER)
    }

    fun remove(context: Context, m: MyArea) = keep(context, all.value - m)

    private fun keep(context: Context, now: List<MyArea>) {
        all.value = now
        runCatching { file(context).writeText(MyArea.write(now)) }
    }

    /** Blocking: what the driver has of their own, for a drive, with the list of everyone's places in use. */
    fun sources(context: Context): List<RoadEventSources.Source> {
        PlacesFile.ready(context)
        return listOfNotNull(RoadFeedKeys.kept(context)) + all.value.map { it.source() }
    }

    private const val KIND = 30078 // app data, as a log
    private const val TAG = "navstr-place"
    private const val KEEP_DAYS = 14L

    /**
     * Sends the name of the place and the link to the relays, signed with a key made for this one note,
     * and true when one took it. road-data's robot reads them there, tests the link, and opens a page for
     * it on GitHub. It is not encrypted: it is meant for everyone.
     */
    internal suspend fun suggest(context: Context, m: MyArea): Boolean = withContext(Dispatchers.IO) {
        val http = http ?: return@withContext false
        val random = SecureRandom()
        val secret = generateSequence { ByteArray(32).also(random::nextBytes) }.first(Schnorr::validSecret)
        val now = System.currentTimeMillis() / 1000
        val id = Hex.encode(ByteArray(4).also(random::nextBytes))
        val tags = listOf(listOf("d", "$TAG-$id"), listOf("t", TAG), listOf("expiration", (now + KEEP_DAYS * 86_400).toString()))
        val event = NostrEvent.signed(secret, now, KIND, tags, MyArea.suggestion(m.name, m.link)) ?: return@withContext false
        val took = NostrRelays.publish(http, NostrRelays.DEFAULT, event)
        Log.i("VelaPlaces", "a suggested place: $took relay(s) took it")
        if (took > 0) add(context, m.copy(suggested = true))
        took > 0
    }
}
