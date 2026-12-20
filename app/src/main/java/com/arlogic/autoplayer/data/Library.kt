package com.arlogic.autoplayer.data

import android.content.Context
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/** Single source of truth for the media library, shared by the UI and the playback service. */
object Library {
    private var appContext: Context? = null
    private val mutex = Mutex()
    private var loaded = false

    val local = MutableStateFlow<List<Track>>(emptyList())
    val streams = MutableStateFlow<List<Track>>(emptyList())
    val playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val favorites = MutableStateFlow<Set<String>>(emptySet())
    val links = MutableStateFlow<List<SavedLink>>(emptyList())

    @Synchronized
    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        loadState()
    }

    suspend fun ensureLoaded() {
        mutex.withLock {
            if (!loaded || local.value.isEmpty()) scanLocked()
        }
    }

    suspend fun refresh() {
        mutex.withLock { scanLocked() }
    }

    private suspend fun scanLocked() {
        val ctx = appContext ?: return
        local.value = withContext(Dispatchers.IO) { MediaScanner.scan(ctx) }
        loaded = true
    }

    // ---- queries -------------------------------------------------------------------------

    fun all(): List<Track> = local.value + streams.value

    fun byId(id: String): Track? = all().firstOrNull { it.id == id }

    fun albums(): List<String> = local.value.map { it.album }.distinct().sortedBy { it.lowercase() }
    fun artists(): List<String> = local.value.map { it.artist }.distinct().sortedBy { it.lowercase() }
    fun folders(): List<String> = local.value.map { it.folder }.distinct().sortedBy { it.lowercase() }

    fun tracksFor(key: String): List<Track> {
        val all = all()
        return when {
            key == "songs" -> local.value
            key == "fav" -> all.filter { it.id in favorites.value }
            key == "streams" -> streams.value
            key.startsWith("album:") -> local.value.filter { it.album == key.removePrefix("album:") }
            key.startsWith("artist:") -> local.value.filter { it.artist == key.removePrefix("artist:") }
            key.startsWith("folder:") -> local.value.filter { it.folder == key.removePrefix("folder:") }
            key.startsWith("pl:") -> {
                val pl = playlists.value.firstOrNull { it.id == key.removePrefix("pl:") }
                pl?.trackIds?.mapNotNull { id -> all.firstOrNull { it.id == id } } ?: emptyList()
            }
            else -> emptyList()
        }
    }

    fun search(query: String): List<Track> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return all().filter {
            it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true)
        }.take(100)
    }

    // ---- favorites / playlists -----------------------------------------------------------

    fun toggleFavorite(trackId: String) {
        favorites.value = if (trackId in favorites.value) favorites.value - trackId else favorites.value + trackId
        saveState()
    }

    fun createPlaylist(name: String): Playlist {
        val p = Playlist(UUID.randomUUID().toString(), name.trim().ifEmpty { "New playlist" }, emptyList())
        playlists.value = playlists.value + p
        saveState()
        return p
    }

    fun deletePlaylist(id: String) {
        playlists.value = playlists.value.filterNot { it.id == id }
        saveState()
    }

    fun addToPlaylist(playlistId: String, trackId: String) {
        playlists.value = playlists.value.map {
            if (it.id == playlistId && trackId !in it.trackIds) it.copy(trackIds = it.trackIds + trackId) else it
        }
        saveState()
    }

    fun removeFromPlaylist(playlistId: String, trackId: String) {
        playlists.value = playlists.value.map {
            if (it.id == playlistId) it.copy(trackIds = it.trackIds - trackId) else it
        }
        saveState()
    }

    // ---- YouTube links -------------------------------------------------------------------

    fun addLink(title: String, url: String, group: String) {
        val l = SavedLink(
            UUID.randomUUID().toString(),
            title.trim().ifEmpty { url.trim() },
            url.trim(),
            group.trim().ifEmpty { "Saved links" },
        )
        links.value = links.value + l
        saveState()
    }

    fun removeLink(id: String) {
        links.value = links.value.filterNot { it.id == id }
        saveState()
    }

    // ---- podcasts / RSS / direct streams -------------------------------------------------

    fun addStreamUrl(url: String, title: String = ""): Track {
        val u = url.trim()
        val t = Track(
            id = "s" + UUID.randomUUID().toString(),
            title = title.trim().ifEmpty { u.substringAfterLast('/').substringBefore('?').ifEmpty { u } },
            artist = "Stream",
            album = "Streams",
            uri = u,
            durationMs = 0L,
            folder = "Streams",
            isStream = true,
        )
        streams.value = streams.value + t
        saveState()
        return t
    }

    fun removeStream(id: String) {
        streams.value = streams.value.filterNot { it.id == id }
        saveState()
    }

    /** Downloads and parses an RSS/podcast feed, adding up to 50 episodes. Returns episodes added. */
    suspend fun importFeed(feedUrl: String): Int {
        val items = withContext(Dispatchers.IO) { fetchFeed(feedUrl.trim()) }
        val existing = streams.value.map { it.uri }.toSet()
        val fresh = items.filter { it.uri !in existing }
        streams.value = streams.value + fresh
        saveState()
        return fresh.size
    }

    private fun fetchFeed(feedUrl: String): List<Track> {
        val conn = URL(feedUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 20000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "ArLogicPlayer/1.0")
        return try {
            conn.inputStream.use { stream ->
                val p = Xml.newPullParser()
                p.setInput(stream, null)
                var feedTitle = ""
                var feedImage: String? = null
                var inItem = false
                var title = ""
                var enclosure: String? = null
                val out = ArrayList<Track>()
                var ev = p.eventType
                while (ev != XmlPullParser.END_DOCUMENT && out.size < 50) {
                    when (ev) {
                        XmlPullParser.START_TAG -> when {
                            p.name == "item" -> { inItem = true; title = ""; enclosure = null }
                            p.name == "title" -> {
                                val t = p.nextText().trim()
                                if (inItem) title = t else if (feedTitle.isEmpty()) feedTitle = t
                            }
                            p.name == "enclosure" && inItem -> enclosure = p.getAttributeValue(null, "url")
                            p.name == "itunes:image" && !inItem -> feedImage = p.getAttributeValue(null, "href")
                        }
                        XmlPullParser.END_TAG -> if (p.name == "item") {
                            inItem = false
                            val enc = enclosure
                            if (enc != null) {
                                out.add(
                                    Track(
                                        id = "s" + UUID.randomUUID().toString(),
                                        title = title.ifEmpty { "Episode" },
                                        artist = feedTitle.ifEmpty { "Podcast" },
                                        album = feedTitle.ifEmpty { "Podcast" },
                                        uri = enc,
                                        durationMs = 0L,
                                        folder = "Podcasts",
                                        isStream = true,
                                        artworkUri = feedImage,
                                    ),
                                )
                            }
                        }
                    }
                    ev = p.next()
                }
                out
            }
        } finally {
            conn.disconnect()
        }
    }

    // ---- persistence ---------------------------------------------------------------------

    private fun stateFile(): File? = appContext?.let { File(it.filesDir, "library.json") }

    private fun saveState() {
        val f = stateFile() ?: return
        try {
            val o = JSONObject()
            o.put("favorites", JSONArray(favorites.value.toList()))
            o.put("playlists", JSONArray().also { arr ->
                playlists.value.forEach { p ->
                    arr.put(JSONObject().put("id", p.id).put("name", p.name).put("tracks", JSONArray(p.trackIds)))
                }
            })
            o.put("links", JSONArray().also { arr ->
                links.value.forEach { l ->
                    arr.put(JSONObject().put("id", l.id).put("title", l.title).put("url", l.url).put("group", l.group))
                }
            })
            o.put("streams", JSONArray().also { arr ->
                streams.value.forEach { t ->
                    arr.put(
                        JSONObject().put("id", t.id).put("title", t.title).put("artist", t.artist)
                            .put("album", t.album).put("uri", t.uri).put("artwork", t.artworkUri ?: ""),
                    )
                }
            })
            f.writeText(o.toString())
        } catch (_: Exception) {
        }
    }

    private fun loadState() {
        val f = stateFile() ?: return
        if (!f.exists()) return
        try {
            val o = JSONObject(f.readText())
            val fav = o.optJSONArray("favorites")
            if (fav != null) favorites.value = (0 until fav.length()).map { fav.getString(it) }.toSet()
            val pls = o.optJSONArray("playlists")
            if (pls != null) playlists.value = (0 until pls.length()).map { i ->
                val j = pls.getJSONObject(i)
                val ids = j.optJSONArray("tracks")
                Playlist(j.getString("id"), j.getString("name"), (0 until (ids?.length() ?: 0)).map { ids!!.getString(it) })
            }
            val lk = o.optJSONArray("links")
            if (lk != null) links.value = (0 until lk.length()).map { i ->
                val j = lk.getJSONObject(i)
                SavedLink(j.getString("id"), j.getString("title"), j.getString("url"), j.getString("group"))
            }
            val st = o.optJSONArray("streams")
            if (st != null) streams.value = (0 until st.length()).map { i ->
                val j = st.getJSONObject(i)
                Track(
                    id = j.getString("id"), title = j.getString("title"), artist = j.getString("artist"),
                    album = j.getString("album"), uri = j.getString("uri"), durationMs = 0L,
                    folder = "Streams", isStream = true,
                    artworkUri = j.optString("artwork").ifEmpty { null },
                )
            }
        } catch (_: Exception) {
        }
    }
}
