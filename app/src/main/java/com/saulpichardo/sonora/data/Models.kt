package com.saulpichardo.sonora.data

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import java.io.File
import java.text.Collator
import java.util.Locale

const val FAV_ID = "fav"

/** Si cambia la forma de leer las etiquetas, se sube este número para volver a leer todo. */
const val SCAN_VERSION = 3

private val ARTIST_SPLIT = Regex("\\s*(?:,|;|&|\\bfeat\\b\\.?|\\bft\\b\\.?|\\bfeaturing\\b)\\s*", RegexOption.IGNORE_CASE)

/** "Alex Zurdo, Funky & Redimi2 feat. Nacho" → [Alex Zurdo, Funky, Redimi2, Nacho] */
fun splitArtists(s: String): List<String> =
    s.split(ARTIST_SPLIT).map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

val collator: Collator = Collator.getInstance(Locale("es")).apply { strength = Collator.PRIMARY }

fun albumKeyOf(album: String, albumArtist: String, folder: String): String =
    album.lowercase().trim() + "|" + albumArtist.lowercase().trim().ifEmpty { folder }

data class Track(
    val id: String,          // = uri del archivo
    val uri: String,
    val title: String,
    val artist: String,
    val albumArtist: String,
    val album: String,
    val trackNo: Int,
    val disc: Int,
    val year: Int,
    val durationMs: Long,
    val folder: String,      // id del documento de la carpeta que contiene el archivo
    val root: String,        // carpeta elegida por el usuario (uri del árbol)
    val size: Long,
    val modified: Long,
    val cover: String?,      // ruta local de la carátula
    val v: Int = 0,          // versión del escaneo que leyó esta canción
    val lyrics: String? = null, // uri del archivo .lrc con el mismo nombre
) {
    val artists: List<String> get() = splitArtists(artist).ifEmpty { listOf("Artista desconocido") }

    val albumKey: String get() = albumKeyOf(album, albumArtist, folder)

    fun toMediaItem(): MediaItem {
        val u = Uri.parse(uri)
        return MediaItem.Builder()
            .setMediaId(id)
            .setUri(u)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(u).build())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .setAlbumArtist(albumArtist.ifEmpty { null })
                    .setArtworkUri(
                        cover?.let { c ->
                            // Las portadas de podcasts son enlaces; las de canciones, archivos locales
                            if (c.startsWith("http://") || c.startsWith("https://")) Uri.parse(c) else Uri.fromFile(File(c))
                        }
                    )
                    .build()
            )
            .build()
    }
}

data class Album(
    val key: String,
    val title: String,
    val artist: String,
    val year: Int,
    val tracks: List<Track>,
    val cover: String?,
) {
    val durationMs: Long get() = tracks.sumOf { it.durationMs }
}

/** Cambios que el usuario hizo a mano (no se escriben en el archivo de audio). */
data class TagOverride(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val cover: String? = null,
)

data class Artist(
    val key: String,
    val name: String,
    val tracks: List<Track>,
    val cover: String?,
)

data class Playlist(
    val id: String,
    val name: String,
    val trackIds: List<String>,
    val updated: Long,
)

data class ScanState(val done: Int, val total: Int, val current: String)

/** Biblioteca ya organizada: álbumes, canciones ordenadas y búsqueda rápida por id. */
data class LibraryState(val tracks: List<Track> = emptyList(), val loaded: Boolean = false) {
    val byId: Map<String, Track> = tracks.associateBy { it.id }

    val songs: List<Track> = tracks.sortedWith { a, b -> collator.compare(a.title, b.title) }

    val albums: List<Album> = tracks.groupBy { it.albumKey }.map { (key, list) ->
        val sorted = list.sortedWith(
            compareBy<Track>({ it.disc }, { it.trackNo }).thenComparator { a, b -> collator.compare(a.title, b.title) }
        )
        val albumArtist = sorted.firstOrNull { it.albumArtist.isNotBlank() }?.albumArtist
        val artists = sorted.map { it.artist }.distinct()
        Album(
            key = key,
            title = sorted.first().album,
            artist = albumArtist ?: if (artists.size > 2) "Varios artistas" else artists.joinToString(", "),
            year = sorted.firstOrNull { it.year > 0 }?.year ?: 0,
            tracks = sorted,
            cover = sorted.firstNotNullOfOrNull { it.cover },
        )
    }.sortedWith { a, b -> collator.compare(a.title, b.title) }

    val albumMap: Map<String, Album> = albums.associateBy { it.key }

    val artists: List<Artist> = run {
        val groups = LinkedHashMap<String, Pair<String, MutableList<Track>>>()
        for (t in songs) {
            for (name in t.artists) {
                groups.getOrPut(name.lowercase()) { name to mutableListOf() }.second.add(t)
            }
        }
        groups.map { (key, v) -> Artist(key, v.first, v.second, v.second.firstNotNullOfOrNull { it.cover }) }
            .sortedWith { a, b -> collator.compare(a.name, b.name) }
    }

    val artistMap: Map<String, Artist> = artists.associateBy { it.key }

    // Textos ya sin acentos ni mayúsculas para que la búsqueda no los recalcule con cada letra
    val songSearch: List<Pair<Track, String>> = songs.map { it to normText("${it.title} ${it.artist} ${it.album}") }
    val albumSearch: List<Pair<Album, String>> = albums.map { it to normText(it.title + " " + it.artist) }
    val artistSearch: List<Pair<Artist, String>> = artists.map { it to normText(it.name) }
}
