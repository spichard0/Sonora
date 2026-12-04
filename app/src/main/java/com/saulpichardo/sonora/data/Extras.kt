package com.saulpichardo.sonora.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer

// ---------- Red ----------

class HttpError(val code: Int, val body: String) : Exception("HTTP $code")

object Net {
    private fun open(url: String, headers: Map<String, String>): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 20000
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        return c
    }

    private fun read(c: HttpURLConnection): String {
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        if (code !in 200..299) throw HttpError(code, body)
        return body
    }

    fun get(url: String, headers: Map<String, String> = emptyMap()): String = read(open(url, headers))

    fun postForm(url: String, form: String, headers: Map<String, String> = emptyMap()): String {
        val c = open(url, headers + ("Content-Type" to "application/x-www-form-urlencoded"))
        c.requestMethod = "POST"
        c.doOutput = true
        c.outputStream.use { it.write(form.toByteArray()) }
        return read(c)
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}

// ---------- Texto ----------

fun normText(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase().trim()

/** "Bye Bye (feat. X) - Remix" → "bye bye" (para comparar títulos). */
fun cleanTitle(s: String): String =
    normText(s.replace(Regex("\\s*[(\\[].*?[)\\]]"), "").substringBefore(" - "))
        .replace(Regex("[^\\p{L}\\p{N} ]"), "").replace(Regex("\\s+"), " ").trim()

/** Busca en la biblioteca la canción que corresponde a un título y artistas. */
fun matchTrack(lib: LibraryState, title: String, artists: List<String>): Track? {
    val t = cleanTitle(title)
    if (t.isEmpty()) return null
    val candidates = lib.tracks.filter { cleanTitle(it.title) == t }
    if (candidates.isEmpty()) return null
    val wanted = artists.map { normText(it) }.toSet()
    return candidates.firstOrNull { c -> c.artists.any { normText(it) in wanted } } ?: candidates.first()
}

fun fileNameOf(uri: String): String = Uri.decode(uri).substringAfterLast('/').substringAfterLast(':')

fun displayName(context: Context, uri: Uri): String? = try {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
} catch (_: Exception) {
    null
}

// ---------- Letras (.lrc) ----------

data class LyricLine(val timeMs: Long, val text: String)

/** Lee un archivo .lrc. Si no tiene tiempos, devuelve las líneas con tiempo -1. */
fun parseLrc(raw: String): List<LyricLine> {
    val tag = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
    val out = ArrayList<LyricLine>()
    var timed = false
    raw.lineSequence().forEach { line ->
        val matches = tag.findAll(line).toList()
        val text = line.replace(tag, "").trim()
        if (matches.isEmpty()) {
            if (text.isNotEmpty() && !Regex("^\\[[a-zA-Z]+:.*]$").matches(line.trim())) out.add(LyricLine(-1, text))
        } else {
            timed = true
            matches.forEach { m ->
                val min = m.groupValues[1].toLong()
                val sec = m.groupValues[2].toLong()
                val fracStr = m.groupValues[3]
                val frac = when (fracStr.length) {
                    0 -> 0L
                    1 -> fracStr.toLong() * 100
                    2 -> fracStr.toLong() * 10
                    else -> fracStr.take(3).toLong()
                }
                out.add(LyricLine(min * 60000 + sec * 1000 + frac, text))
            }
        }
    }
    return if (timed) out.filter { it.timeMs >= 0 }.sortedBy { it.timeMs } else out
}

// ---------- Spotify (importar playlists) ----------

data class SpotifyImport(val name: String, val tracks: List<Pair<String, List<String>>>)

object Spotify {
    private val ID = Regex("playlist[/=:]([A-Za-z0-9]{22})")

    fun playlistId(link: String): String? = ID.find(link)?.groupValues?.get(1)
        ?: link.trim().takeIf { Regex("^[A-Za-z0-9]{22}$").matches(it) }

    private fun token(clientId: String, secret: String): String {
        val basic = Base64.encodeToString("$clientId:$secret".toByteArray(), Base64.NO_WRAP)
        val body = Net.postForm(
            "https://accounts.spotify.com/api/token",
            "grant_type=client_credentials",
            mapOf("Authorization" to "Basic $basic"),
        )
        return JSONObject(body).getString("access_token")
    }

    fun fetchPlaylist(clientId: String, secret: String, playlistId: String): SpotifyImport {
        val auth = mapOf("Authorization" to "Bearer " + token(clientId, secret))
        val name = JSONObject(Net.get("https://api.spotify.com/v1/playlists/$playlistId?fields=name", auth))
            .optString("name", "Playlist de Spotify")
        val tracks = ArrayList<Pair<String, List<String>>>()
        var next: String? = "https://api.spotify.com/v1/playlists/$playlistId/tracks?limit=100&fields=" +
            Net.enc("next,items(track(name,artists(name)))")
        var guard = 0
        while (next != null && guard++ < 50) {
            val page = JSONObject(Net.get(next, auth))
            val items = page.optJSONArray("items") ?: JSONArray()
            for (i in 0 until items.length()) {
                val t = items.optJSONObject(i)?.optJSONObject("track") ?: continue
                val artists = t.optJSONArray("artists") ?: JSONArray()
                tracks.add(t.optString("name") to (0 until artists.length()).map { artists.getJSONObject(it).optString("name") })
            }
            next = if (page.isNull("next")) null else page.optString("next").ifEmpty { null }
        }
        return SpotifyImport(name, tracks)
    }
}

// ---------- Jamendo (música libre) ----------

data class JamendoTrack(
    val id: String,
    val name: String,
    val artist: String,
    val album: String,
    val image: String,
    val download: String,
    val durationSec: Int,
)

object Jamendo {
    fun search(clientId: String, query: String): List<JamendoTrack> {
        val url = "https://api.jamendo.com/v3.0/tracks/?client_id=" + Net.enc(clientId) +
            "&format=json&limit=40&audiodownload_allowed=true&audioformat=mp32" +
            (if (query.isBlank()) "&order=popularity_week" else "&search=" + Net.enc(query))
        val o = JSONObject(Net.get(url))
        val headers = o.optJSONObject("headers")
        if (headers != null && headers.optString("status") == "failed") {
            throw HttpError(401, headers.optString("error_message"))
        }
        val arr = o.optJSONArray("results") ?: JSONArray()
        return (0 until arr.length()).mapNotNull { i ->
            val r = arr.optJSONObject(i) ?: return@mapNotNull null
            val dl = r.optString("audiodownload")
            if (dl.isEmpty()) return@mapNotNull null
            JamendoTrack(
                id = r.optString("id"),
                name = r.optString("name"),
                artist = r.optString("artist_name"),
                album = r.optString("album_name"),
                image = r.optString("image"),
                download = dl,
                durationSec = r.optInt("duration"),
            )
        }
    }
}

// ---------- Listas .m3u ----------

object M3u {
    fun export(tracks: List<Track>): String = buildString {
        append("#EXTM3U\n")
        tracks.forEach { t ->
            append("#EXTINF:").append(t.durationMs / 1000).append(',').append(t.artist).append(" - ").append(t.title).append('\n')
            append(fileNameOf(t.uri)).append('\n')
        }
    }

    /** Devuelve las canciones encontradas y las líneas que no se pudieron emparejar. */
    fun import(text: String, lib: LibraryState): Pair<List<Track>, List<String>> {
        val byFile = lib.tracks.groupBy { fileNameOf(it.uri).lowercase() }
        val found = ArrayList<Track>()
        val missing = ArrayList<String>()
        var pendingInfo: String? = null
        text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                pendingInfo = line.substringAfter(',', "").trim()
            } else if (!line.startsWith("#")) {
                val file = line.replace('\\', '/').substringAfterLast('/').lowercase()
                var t = byFile[file]?.firstOrNull()
                val info = pendingInfo
                if (t == null && info != null && info.contains(" - ")) {
                    t = matchTrack(lib, info.substringAfter(" - "), listOf(info.substringBefore(" - ")))
                }
                if (t != null) found.add(t) else missing.add(info ?: file)
                pendingInfo = null
            }
        }
        return found.distinctBy { it.id } to missing
    }
}

// ---------- Copia de seguridad ----------

object Backup {
    fun export(
        lib: LibraryState,
        playlists: List<Playlist>,
        stats: Stats.Data,
        overrides: Map<String, TagOverride>,
    ): String {
        fun ref(id: String): JSONObject {
            val t = lib.byId[id]
            return JSONObject().put("id", id).put("title", t?.title ?: "").put("artist", t?.artist ?: "")
        }
        val pls = JSONArray()
        playlists.forEach { p ->
            val ids = JSONArray()
            p.trackIds.forEach { ids.put(ref(it)) }
            pls.put(JSONObject().put("id", p.id).put("name", p.name).put("updated", p.updated).put("tracks", ids))
        }
        val ov = JSONObject()
        overrides.forEach { (k, v) ->
            ov.put(k, JSONObject().put("title", v.title ?: JSONObject.NULL).put("artist", v.artist ?: JSONObject.NULL).put("album", v.album ?: JSONObject.NULL))
        }
        return JSONObject()
            .put("app", "Sonora")
            .put("version", 1)
            .put("created", System.currentTimeMillis())
            .put("playlists", pls)
            .put("stats", Stats.toJson(stats))
            .put("overrides", ov)
            .toString(2)
    }

    data class Restored(
        val playlists: List<Playlist>,
        val stats: Stats.Data?,
        val overrides: Map<String, TagOverride>,
    )

    fun import(text: String, lib: LibraryState): Restored {
        val o = JSONObject(text)
        fun resolve(ref: JSONObject): String? {
            val id = ref.optString("id")
            if (lib.byId.containsKey(id)) return id
            return matchTrack(lib, ref.optString("title"), listOf(ref.optString("artist")))?.id
        }
        val pls = ArrayList<Playlist>()
        val arr = o.optJSONArray("playlists") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: continue
            val refs = p.optJSONArray("tracks") ?: JSONArray()
            val ids = (0 until refs.length()).mapNotNull { j -> refs.optJSONObject(j)?.let { resolve(it) } }.distinct()
            pls.add(Playlist(p.optString("id"), p.optString("name"), ids, p.optLong("updated")))
        }
        val stats = o.optJSONObject("stats")?.let { Stats.fromJson(it) }
        val ov = HashMap<String, TagOverride>()
        o.optJSONObject("overrides")?.let { m ->
            m.keys().forEach { k ->
                val v = m.getJSONObject(k)
                fun str(n: String) = if (v.isNull(n)) null else v.optString(n).ifEmpty { null }
                ov[k] = TagOverride(str("title"), str("artist"), str("album"))
            }
        }
        return Restored(pls, stats, ov)
    }
}
