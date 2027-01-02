package app.vela.data

import android.content.Context
import app.vela.core.data.RoadEventSources
import app.vela.core.data.RoadPlaces
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The list of places whose road works everyone gets ([RoadPlaces]): the copy in `assets/places.json`,
 * and the one on road-data's page, asked for about once a day, so a place somebody added reaches this
 * phone with no new version. The one with the higher version is used. It is a few KB.
 */
object PlacesFile {
    private const val URL = "https://cnghockey.github.io/road-data/places.json"
    private const val BUNDLED = "places.json"
    private const val ASK_AGAIN_MS = 20L * 60 * 60 * 1000

    @Volatile private var version = 0L

    private fun downloaded(context: Context) = File(context.filesDir, "road_places.json")

    /** Blocking: the list is in [RoadEventSources.places] after this. */
    @Synchronized
    fun ready(context: Context) {
        if (version > 0) return
        val own = runCatching { RoadPlaces.parse(context.assets.open(BUNDLED).bufferedReader().use { it.readText() }) }.getOrNull()
        val kept = runCatching { RoadPlaces.parse(downloaded(context).readText()) }.getOrNull()
        use(listOfNotNull(own, kept).maxByOrNull { it.version } ?: return)
    }

    private fun use(l: RoadPlaces.Listed) {
        RoadEventSources.places = l.sources
        version = l.version
    }

    private val http: OkHttpClient by lazy { OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build() }

    /** Asks for the list when the last answer is a day old. Any failure keeps the one in use. */
    suspend fun refresh(context: Context) = withContext(Dispatchers.IO) {
        ready(context)
        val file = downloaded(context)
        if (System.currentTimeMillis() - file.lastModified() in 0 until ASK_AGAIN_MS) return@withContext
        runCatching {
            val text = http.newCall(Request.Builder().url(URL).build()).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else return@withContext }
            val list = RoadPlaces.parse(text) ?: return@withContext
            val tmp = File(context.filesDir, "road_places.json.tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(file)) { tmp.copyTo(file, overwrite = true); tmp.delete() }
            synchronized(this@PlacesFile) { if (list.version > version) use(list) }
        }
        Unit
    }
}
