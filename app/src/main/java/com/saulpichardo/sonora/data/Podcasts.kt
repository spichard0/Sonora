package com.saulpichardo.sonora.data

import android.content.Context
import android.net.Uri
import android.text.Html
import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale

// ---------- Modelos ----------

/** Un podcast (su feed RSS). El id es la dirección del feed. */
data class Podcast(
    val feedUrl: String,
    val title: String,
    val author: String,
    val image: String?,
    val description: String = "",
    val lastChecked: Long = 0L,
    val lastOpened: Long = 0L,
)

data class Episode(
    val key: String,          // "pod:…" — también es el id del MediaItem
    val feedUrl: String,
    val title: String,
    val description: String,
    val audioUrl: String,
    val published: Long,
    val durationMs: Long,
    val image: String?,
)

/** Lo que el usuario hizo con un episodio: dónde se quedó, si lo terminó y si está descargado. */
data class EpisodeState(
    val positionMs: Long = 0L,
    val played: Boolean = false,
    val file: String? = null,
)

data class PodcastSearchResult(
    val title: String,
    val author: String,
    val image: String?,
    val feedUrl: String,
)

const val EPISODE_PREFIX = "pod:"

fun isEpisodeId(id: String?): Boolean = id != null && id.startsWith(EPISODE_PREFIX)

fun episodeKey(feedUrl: String, guid: String): String =
    EPISODE_PREFIX + LibraryRepository.md5((feedUrl + "|" + guid).toByteArray()).take(20)

/** Convierte un episodio en Track para que el reproductor y la interfaz lo traten como una canción. */
fun Episode.toTrack(podcast: Podcast?, state: EpisodeState?): Track {
    val local = state?.file?.takeIf { File(it).exists() }
    return Track(
        id = key,
        uri = if (local != null) Uri.fromFile(File(local)).toString() else audioUrl,
        title = title,
        artist = podcast?.title ?: "Podcast",
        albumArtist = "",
        album = podcast?.title ?: title,
        trackNo = 0,
        disc = 0,
        year = 0,
        durationMs = durationMs,
        folder = "",
        root = feedUrl,
        size = 0L,
        modified = published,
        cover = image ?: podcast?.image,
    )
}

// ---------- Red: buscar y leer feeds ----------

object PodcastApi {

    private const val UA = "Mozilla/5.0 (Linux; Android) Sonora/1.0"

    /** Descarga texto siguiendo redirecciones (también de http a https, que Java no sigue solo). */
    private fun fetch(url: String): String {
        var current = url
        repeat(6) {
            val c = URL(current).openConnection() as HttpURLConnection
            c.connectTimeout = 15000
            c.readTimeout = 25000
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml, application/json, */*")
            val code = c.responseCode
            if (code in 300..399) {
                val loc = c.getHeaderField("Location")
                c.disconnect()
                if (loc.isNullOrBlank()) throw HttpError(code, "")
                current = URL(URL(current), loc).toString()
                return@repeat
            }
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val body = stream?.use { it.readBytes() }?.let { decode(it, c.contentType) } ?: ""
            c.disconnect()
            if (code !in 200..299) throw HttpError(code, body.take(300))
            return body
        }
        throw HttpError(310, "Demasiadas redirecciones")
    }

    private fun decode(bytes: ByteArray, contentType: String?): String {
        val fromHeader = contentType?.substringAfter("charset=", "")?.substringBefore(';')?.trim()?.trim('"')
        val head = String(bytes, 0, minOf(bytes.size, 200), Charsets.ISO_8859_1)
        val fromXml = Regex("encoding=[\"']([A-Za-z0-9_\\-]+)[\"']").find(head)?.groupValues?.get(1)
        val name = fromHeader?.ifEmpty { null } ?: fromXml ?: "UTF-8"
        return try { String(bytes, charset(name)) } catch (_: Exception) { String(bytes, Charsets.UTF_8) }
    }

    /** Busca podcasts por nombre en el directorio de Apple Podcasts (gratis, sin clave). */
    fun search(term: String): List<PodcastSearchResult> {
        val country = Locale.getDefault().country.ifEmpty { "US" }
        val url = "https://itunes.apple.com/search?media=podcast&entity=podcast&limit=30" +
            "&country=" + Net.enc(country) + "&term=" + Net.enc(term)
        val arr = JSONObject(fetch(url)).optJSONArray("results") ?: JSONArray()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val feed = o.optString("feedUrl")
            if (feed.isEmpty()) return@mapNotNull null
            PodcastSearchResult(
                title = o.optString("collectionName", o.optString("trackName")),
                author = o.optString("artistName"),
                image = o.optString("artworkUrl600").ifEmpty { o.optString("artworkUrl100") }.ifEmpty { null },
                feedUrl = feed,
            )
        }.distinctBy { it.feedUrl }
    }

    /** Lee un feed RSS y devuelve el podcast y sus episodios (los más nuevos primero). */
    fun fetchFeed(feedUrl: String): Pair<Podcast, List<Episode>> = parseFeed(feedUrl, fetch(feedUrl))

    fun parseFeed(feedUrl: String, xml: String): Pair<Podcast, List<Episode>> {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        try { p.setFeature("http://xmlpull.org/v1/doc/features.html#relaxed", true) } catch (_: Exception) {}
        p.setInput(StringReader(xml))

        var chTitle = ""
        var chAuthor = ""
        var chImage: String? = null
        var chDesc = ""

        var inItem = false
        var inChannelImage = false
        var title = ""
        var guid = ""
        var audio = ""
        var desc = ""
        var pub = 0L
        var dur = 0L
        var img: String? = null
        val episodes = ArrayList<Episode>()

        var event = p.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (p.name) {
                    "item" -> {
                        inItem = true
                        title = ""; guid = ""; audio = ""; desc = ""; pub = 0L; dur = 0L; img = null
                    }
                    "image" -> if (!inItem) inChannelImage = true
                    "url" -> if (inChannelImage) {
                        val u = readText(p)
                        if (chImage == null && u.isNotBlank()) chImage = u.trim()
                    }
                    "itunes:image" -> {
                        val href = p.getAttributeValue(null, "href")?.trim()
                        if (!href.isNullOrEmpty()) {
                            if (inItem) img = href else chImage = href
                        }
                    }
                    "enclosure" -> if (inItem && audio.isEmpty()) {
                        val url = p.getAttributeValue(null, "url")?.trim() ?: ""
                        val type = p.getAttributeValue(null, "type") ?: ""
                        if (url.isNotEmpty() && (type.isEmpty() || type.startsWith("audio") || type.startsWith("video"))) audio = url
                    }
                    "title" -> {
                        val t = readText(p).trim()
                        if (inItem) title = t else if (!inChannelImage && chTitle.isEmpty()) chTitle = t
                    }
                    "itunes:author" -> {
                        val t = readText(p).trim()
                        if (!inItem && chAuthor.isEmpty()) chAuthor = t
                    }
                    "guid" -> if (inItem) guid = readText(p).trim()
                    "pubDate" -> if (inItem) pub = parseDate(readText(p).trim())
                    "itunes:duration" -> if (inItem) dur = parseDuration(readText(p).trim())
                    "description", "itunes:summary", "content:encoded" -> {
                        val t = readText(p)
                        if (inItem) {
                            if (desc.isEmpty() || p.name == "content:encoded") desc = t
                        } else if (chDesc.isEmpty()) {
                            chDesc = t
                        }
                    }
                }
            } else if (event == XmlPullParser.END_TAG) {
                when (p.name) {
                    "image" -> inChannelImage = false
                    "item" -> {
                        if (audio.isNotEmpty()) {
                            episodes.add(
                                Episode(
                                    key = episodeKey(feedUrl, guid.ifEmpty { audio }),
                                    feedUrl = feedUrl,
                                    title = title.ifEmpty { "Episodio" },
                                    description = cleanHtml(desc),
                                    audioUrl = audio,
                                    published = pub,
                                    durationMs = dur,
                                    image = img,
                                )
                            )
                        }
                        inItem = false
                    }
                }
            }
            event = p.next()
        }
        val podcast = Podcast(
            feedUrl = feedUrl,
            title = chTitle.ifEmpty { "Podcast" },
            author = chAuthor,
            image = chImage,
            description = cleanHtml(chDesc),
            lastChecked = System.currentTimeMillis(),
        )
        return podcast to episodes.distinctBy { it.key }.sortedByDescending { it.published }.take(300)
    }

    /** Lee el texto de la etiqueta actual (incluido CDATA) aunque tenga etiquetas dentro. */
    private fun readText(p: XmlPullParser): String {
        val depth = p.depth
        val sb = StringBuilder()
        while (true) {
            val e = p.next()
            if (e == XmlPullParser.TEXT) sb.append(p.text)
            if (e == XmlPullParser.END_DOCUMENT) break
            if (e == XmlPullParser.END_TAG && p.depth == depth) break
        }
        return sb.toString()
    }

    private val DATE_FORMATS = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm:ss z",
        "EEE, d MMM yyyy HH:mm:ss Z",
        "EEE, d MMM yyyy HH:mm:ss z",
        "dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm Z",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
    )

    fun parseDate(s: String): Long {
        if (s.isEmpty()) return 0L
        for (f in DATE_FORMATS) {
            val t = try {
                SimpleDateFormat(f, Locale.US).parse(s)?.time
            } catch (_: Exception) {
                null
            }
            if (t != null) return t
        }
        return 0L
    }

    /** "1:02:03", "62:03" o "3723" → milisegundos. */
    fun parseDuration(s: String): Long {
        if (s.isEmpty()) return 0L
        val parts = s.split(':').map { it.trim().substringBefore('.').toLongOrNull() ?: return 0L }
        val secs = parts.fold(0L) { acc, n -> acc * 60 + n }
        return secs * 1000
    }

    fun cleanHtml(s: String): String {
        if (s.isBlank()) return ""
        val text = try {
            Html.fromHtml(s, Html.FROM_HTML_MODE_COMPACT).toString()
        } catch (_: Exception) {
            s
        }
        return text.replace(Regex("\\s+\\n"), "\n").replace(Regex("\\n{3,}"), "\n\n").trim().take(4000)
    }
}

// ---------- Guardado ----------

/** Guarda las suscripciones, sus episodios y el progreso de cada episodio en JSON. */
class PodcastStore(context: Context) {

    private val subsFile = File(context.filesDir, "podcasts.json")
    private val stateFile = File(context.filesDir, "podcast_state.json")

    data class Saved(val podcasts: List<Podcast>, val episodes: Map<String, List<Episode>>)

    fun load(): Saved {
        if (!subsFile.exists()) return Saved(emptyList(), emptyMap())
        return try {
            val arr = JSONArray(subsFile.readText())
            val pods = ArrayList<Podcast>()
            val eps = HashMap<String, List<Episode>>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val feed = o.getString("feed")
                pods.add(
                    Podcast(
                        feedUrl = feed,
                        title = o.optString("title"),
                        author = o.optString("author"),
                        image = o.optString("image").ifEmpty { null },
                        description = o.optString("desc"),
                        lastChecked = o.optLong("checked"),
                        lastOpened = o.optLong("opened"),
                    )
                )
                val ea = o.optJSONArray("episodes") ?: JSONArray()
                eps[feed] = (0 until ea.length()).mapNotNull { j ->
                    val e = ea.optJSONObject(j) ?: return@mapNotNull null
                    Episode(
                        key = e.getString("key"),
                        feedUrl = feed,
                        title = e.optString("title"),
                        description = e.optString("desc"),
                        audioUrl = e.optString("audio"),
                        published = e.optLong("pub"),
                        durationMs = e.optLong("dur"),
                        image = e.optString("image").ifEmpty { null },
                    )
                }
            }
            Saved(pods, eps)
        } catch (_: Exception) {
            Saved(emptyList(), emptyMap())
        }
    }

    @Synchronized
    fun save(podcasts: List<Podcast>, episodes: Map<String, List<Episode>>) {
        val arr = JSONArray()
        podcasts.forEach { p ->
            val ea = JSONArray()
            episodes[p.feedUrl].orEmpty().forEach { e ->
                ea.put(
                    JSONObject()
                        .put("key", e.key).put("title", e.title).put("desc", e.description)
                        .put("audio", e.audioUrl).put("pub", e.published).put("dur", e.durationMs)
                        .put("image", e.image ?: "")
                )
            }
            arr.put(
                JSONObject()
                    .put("feed", p.feedUrl).put("title", p.title).put("author", p.author)
                    .put("image", p.image ?: "").put("desc", p.description)
                    .put("checked", p.lastChecked).put("opened", p.lastOpened)
                    .put("episodes", ea)
            )
        }
        writeAtomic(subsFile, arr.toString())
    }

    fun loadStates(): Map<String, EpisodeState> {
        if (!stateFile.exists()) return emptyMap()
        return try {
            val o = JSONObject(stateFile.readText())
            val m = HashMap<String, EpisodeState>()
            o.keys().forEach { k ->
                val v = o.getJSONObject(k)
                m[k] = EpisodeState(
                    positionMs = v.optLong("pos"),
                    played = v.optBoolean("played"),
                    file = if (v.isNull("file")) null else v.optString("file").ifEmpty { null },
                )
            }
            m
        } catch (_: Exception) {
            emptyMap()
        }
    }

    @Synchronized
    fun saveStates(states: Map<String, EpisodeState>) {
        val o = JSONObject()
        states.forEach { (k, v) ->
            if (v.positionMs > 0 || v.played || v.file != null) {
                o.put(k, JSONObject().put("pos", v.positionMs).put("played", v.played).put("file", v.file ?: JSONObject.NULL))
            }
        }
        writeAtomic(stateFile, o.toString())
    }

    private fun writeAtomic(file: File, text: String) {
        val tmp = File(file.path + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) {
            file.writeText(text)
            tmp.delete()
        }
    }
}
