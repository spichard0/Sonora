package com.saulpichardo.sonora.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.cancellation.CancellationException

/**
 * Lee la música de las carpetas que eligió el usuario (Storage Access Framework),
 * extrae etiquetas y portadas, y guarda la biblioteca y las playlists en JSON.
 */
class LibraryRepository(private val context: Context) {

    private val libFile = File(context.filesDir, "library.json")
    private val plFile = File(context.filesDir, "playlists.json")
    private val coversDir = File(context.filesDir, "covers").apply { mkdirs() }

    data class Snapshot(val folders: List<String>, val tracks: List<Track>)

    private data class Entry(
        val uri: Uri,
        val name: String,
        val folder: String,
        val folderName: String,
        val size: Long,
        val modified: Long,
    )

    // ---------- Persistencia ----------

    fun load(): Snapshot {
        if (!libFile.exists()) return Snapshot(emptyList(), emptyList())
        return try {
            val o = JSONObject(libFile.readText())
            val f = o.optJSONArray("folders") ?: JSONArray()
            val t = o.optJSONArray("tracks") ?: JSONArray()
            Snapshot(
                (0 until f.length()).map { f.getString(it) },
                (0 until t.length()).mapNotNull { i -> runCatching { t.getJSONObject(i).toTrack() }.getOrNull() },
            )
        } catch (e: Exception) {
            Snapshot(emptyList(), emptyList())
        }
    }

    @Synchronized
    fun save(folders: List<String>, tracks: List<Track>) {
        val o = JSONObject()
        o.put("folders", JSONArray(folders))
        val arr = JSONArray()
        tracks.forEach { arr.put(it.toJson()) }
        o.put("tracks", arr)
        writeAtomic(libFile, o.toString())
    }

    fun loadPlaylists(): List<Playlist> {
        if (!plFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(plFile.readText())
            (0 until arr.length()).map { i ->
                val p = arr.getJSONObject(i)
                val ids = p.optJSONArray("ids") ?: JSONArray()
                Playlist(
                    id = p.getString("id"),
                    name = p.getString("name"),
                    trackIds = (0 until ids.length()).map { ids.getString(it) },
                    updated = p.optLong("updated", 0L),
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun savePlaylists(list: List<Playlist>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("ids", JSONArray(p.trackIds))
                    .put("updated", p.updated)
            )
        }
        writeAtomic(plFile, arr.toString())
    }

    private fun writeAtomic(file: File, text: String) {
        val tmp = File(file.path + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) {
            file.writeText(text)
            tmp.delete()
        }
    }

    private fun Track.toJson(): JSONObject = JSONObject()
        .put("id", id).put("uri", uri).put("title", title).put("artist", artist)
        .put("albumArtist", albumArtist).put("album", album).put("trackNo", trackNo)
        .put("disc", disc).put("year", year).put("dur", durationMs).put("folder", folder)
        .put("root", root).put("size", size).put("modified", modified)
        .put("cover", cover ?: JSONObject.NULL)
        .put("v", v)

    private fun JSONObject.toTrack(): Track = Track(
        id = getString("id"),
        uri = getString("uri"),
        title = optString("title"),
        artist = optString("artist"),
        albumArtist = optString("albumArtist"),
        album = optString("album"),
        trackNo = optInt("trackNo"),
        disc = optInt("disc"),
        year = optInt("year"),
        durationMs = optLong("dur"),
        folder = optString("folder"),
        root = optString("root"),
        size = optLong("size"),
        modified = optLong("modified"),
        cover = if (isNull("cover")) null else getString("cover"),
        v = optInt("v", 0),
    )

    // ---------- Escaneo ----------

    /**
     * Recorre las carpetas y devuelve la biblioteca actualizada.
     * Las canciones que no cambiaron se reutilizan sin volver a leer sus etiquetas.
     */
    fun scan(
        folders: List<String>,
        existing: List<Track>,
        isCancelled: () -> Boolean,
        progress: (Int, Int, String) -> Unit,
    ): List<Track> {
        val old = existing.associateBy { it.uri }
        val result = ArrayList<Track>()

        for (folder in folders) {
            val tree = Uri.parse(folder)
            val audio = ArrayList<Entry>()
            val images = HashMap<String, Pair<Int, Uri>>()
            try {
                listTree(tree, audio, images)
            } catch (e: Exception) {
                // Sin acceso a la carpeta (p. ej. memoria SD retirada): conserva lo que había
                result.addAll(existing.filter { it.root == folder })
                continue
            }
            audio.sortWith(compareBy<Entry>({ it.folder }, { it.name.lowercase() }))

            val folderCovers = HashMap<String, String?>()
            audio.forEachIndexed { i, e ->
                if (isCancelled()) throw CancellationException("Escaneo cancelado")
                progress(i + 1, audio.size, e.name)
                val prev = old[e.uri.toString()]
                val prevCover = prev?.cover
                val reusable = prev != null && prev.v == SCAN_VERSION &&
                    prev.size == e.size && prev.modified == e.modified &&
                    (prevCover == null || File(prevCover).exists())
                var track = if (reusable) prev!! else readTrack(e, folder)
                if (track.cover == null) {
                    // Sin carátula dentro del archivo: usa cover.jpg / folder.jpg de la carpeta
                    val img = images[e.folder]
                    if (img != null) {
                        val path = folderCovers.getOrPut(e.folder) { copyFolderImage(img.second) }
                        if (path != null) track = track.copy(cover = path)
                    }
                }
                result.add(track)
            }
        }

        // Las canciones de un álbum sin carátula propia usan la de otra canción del mismo álbum
        val albumCovers = HashMap<String, String>()
        result.forEach { t -> t.cover?.let { albumCovers.putIfAbsent(t.albumKey, it) } }
        return result.map { t -> if (t.cover == null) t.copy(cover = albumCovers[t.albumKey]) else t }
    }

    private fun copyFolderImage(uri: Uri): String? = try {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        if (bytes == null || bytes.isEmpty()) null else saveCover(bytes)
    } catch (_: Exception) {
        null
    }

    /** Guarda la imagen una sola vez aunque varias canciones compartan la misma carátula. */
    private fun saveCover(bytes: ByteArray): String? = try {
        val f = File(coversDir, md5(bytes) + ".img")
        if (!f.exists() || f.length() != bytes.size.toLong()) f.writeBytes(bytes)
        f.absolutePath
    } catch (_: Exception) {
        null
    }

    private fun listTree(tree: Uri, audio: MutableList<Entry>, images: MutableMap<String, Pair<Int, Uri>>) {
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val rootName = rootId.substringAfterLast('/').substringAfterLast(':').ifEmpty { "Música" }
        val stack = ArrayDeque<Pair<String, String>>()
        stack.addLast(rootId to rootName)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        while (stack.isNotEmpty()) {
            val (dirId, dirName) = stack.removeAt(stack.lastIndex)
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, dirId)
            val cursor = context.contentResolver.query(children, projection, null, null, null) ?: continue
            cursor.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: ""
                    val name = c.getString(1) ?: ""
                    val mime = c.getString(2) ?: ""
                    val size = if (c.isNull(3)) 0L else c.getLong(3)
                    val modified = if (c.isNull(4)) 0L else c.getLong(4)
                    if (id.isEmpty() || name.isEmpty() || name.startsWith(".")) {
                        // ignora archivos ocultos
                    } else if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        stack.addLast(id to name)
                    } else if (isAudio(name, mime)) {
                        audio.add(Entry(DocumentsContract.buildDocumentUriUsingTree(tree, id), name, dirId, dirName, size, modified))
                    } else {
                        val score = coverScore(name)
                        if (score > 0 && score > (images[dirId]?.first ?: 0)) {
                            images[dirId] = score to DocumentsContract.buildDocumentUriUsingTree(tree, id)
                        }
                    }
                }
            }
        }
    }

    private fun readTrack(e: Entry, root: String): Track {
        // Valores de respaldo a partir del nombre del archivo: "01 - Artista - Título.mp3"
        var fTitle = e.name.substringBeforeLast('.')
        var fTrack = 0
        Regex("^(\\d{1,3})[\\s._)\\-]+(.+)$").find(fTitle)?.let { m ->
            fTrack = m.groupValues[1].toIntOrNull() ?: 0
            fTitle = m.groupValues[2]
        }
        var fArtist = ""
        val dash = fTitle.indexOf(" - ")
        if (dash > 0) {
            fArtist = fTitle.substring(0, dash).trim()
            fTitle = fTitle.substring(dash + 3).trim()
        }

        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var albumArtist: String? = null
        var trackNo = 0
        var disc = 0
        var year = 0
        var duration = 0L
        var cover: String? = null

        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(context, e.uri)
            fun tag(key: Int) = mmr.extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() }
            title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            albumArtist = tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
            trackNo = leadingNumber(tag(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER))
            disc = leadingNumber(tag(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER))
            year = tag(MediaMetadataRetriever.METADATA_KEY_YEAR)?.let { Regex("\\d{4}").find(it)?.value?.toIntOrNull() } ?: 0
            duration = tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            // Carátula propia de cada canción
            val pic = mmr.embeddedPicture
            if (pic != null && pic.isNotEmpty()) cover = saveCover(pic)
        } catch (_: Throwable) {
        } finally {
            try { mmr.release() } catch (_: Throwable) {}
        }

        val finalTitle = title ?: fTitle
        val finalArtist = artist ?: fArtist.ifEmpty { "Artista desconocido" }
        // Sin nombre de álbum en las etiquetas = sencillo (su propio "álbum" con el nombre de la canción)
        val isSingle = album == null
        return Track(
            id = e.uri.toString(),
            uri = e.uri.toString(),
            title = finalTitle,
            artist = finalArtist,
            albumArtist = albumArtist ?: if (isSingle) finalArtist else "",
            album = album ?: finalTitle,
            trackNo = if (trackNo > 0) trackNo else fTrack,
            disc = disc,
            year = year,
            durationMs = duration,
            folder = e.folder,
            root = root,
            size = e.size,
            modified = e.modified,
            cover = cover,
            v = SCAN_VERSION,
        )
    }

    companion object {
        private val AUDIO_EXT = setOf("mp3", "m4a", "aac", "flac", "ogg", "oga", "opus", "wav", "wma", "amr", "mka", "alac")
        private val PLAYLIST_EXT = setOf("m3u", "m3u8", "pls", "wpl")
        private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp")

        fun isAudio(name: String, mime: String): Boolean {
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext in PLAYLIST_EXT) return false
            return ext in AUDIO_EXT || mime.startsWith("audio/")
        }

        fun coverScore(name: String): Int {
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext !in IMAGE_EXT) return 0
            val base = name.substringBeforeLast('.').lowercase()
            return when {
                base == "cover" || base == "folder" -> 3
                base == "front" || base.startsWith("album") || base.contains("cover") -> 2
                else -> 1
            }
        }

        fun leadingNumber(s: String?): Int = s?.substringBefore('/')?.trim()?.toIntOrNull() ?: 0

        fun md5(bytes: ByteArray): String =
            MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
