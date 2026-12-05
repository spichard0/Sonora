package com.saulpichardo.sonora

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.saulpichardo.sonora.data.Episode
import com.saulpichardo.sonora.data.EpisodeState
import com.saulpichardo.sonora.data.HttpError
import com.saulpichardo.sonora.data.Podcast
import com.saulpichardo.sonora.data.PodcastApi
import com.saulpichardo.sonora.data.PodcastSearchResult
import com.saulpichardo.sonora.data.PodcastStore
import com.saulpichardo.sonora.data.Track
import com.saulpichardo.sonora.data.toTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Podcasts: buscar, suscribirse, leer feeds RSS, recordar dónde te quedaste y descargar episodios.
 * Lo crea MainViewModel; todo se llama desde el hilo principal.
 */
class PodcastManager(
    private val ctx: Context,
    private val scope: CoroutineScope,
    private val toast: (String) -> Unit,
) {
    private val store = PodcastStore(ctx)

    /** Todos los podcasts conocidos (suscritos y los que solo se están viendo). */
    val podcasts = MutableStateFlow<Map<String, Podcast>>(emptyMap())
    /** Dirección de los feeds suscritos, en orden. */
    val subscribed = MutableStateFlow<List<String>>(emptyList())
    val episodes = MutableStateFlow<Map<String, List<Episode>>>(emptyMap())
    val states = MutableStateFlow<Map<String, EpisodeState>>(emptyMap())

    var searchResults by mutableStateOf<List<PodcastSearchResult>>(emptyList())
    var searching by mutableStateOf(false)
    var searchError by mutableStateOf<String?>(null)
    var refreshing by mutableStateOf(false)
    val loadingFeeds = mutableStateMapOf<String, Boolean>()
    val feedErrors = mutableStateMapOf<String, String>()
    val downloads = mutableStateMapOf<String, DlState>()

    private var loaded = false
    private val saveLock = Mutex()

    // ---------- Carga y guardado ----------

    /** Lee lo guardado. Se llama antes de restaurar la cola para poder recuperar episodios. */
    suspend fun load() {
        if (loaded) return
        loaded = true
        val (saved, st) = withContext(Dispatchers.IO) { store.load() to store.loadStates() }
        podcasts.value = saved.podcasts.associateBy { it.feedUrl }
        subscribed.value = saved.podcasts.map { it.feedUrl }
        episodes.value = saved.episodes
        states.value = st
        // Busca episodios nuevos si hace más de una hora que no se revisa
        val old = saved.podcasts.any { System.currentTimeMillis() - it.lastChecked > 3_600_000L }
        if (old) scope.launch { refreshAll(silent = true) }
    }

    private fun saveSubs() {
        scope.launch(Dispatchers.IO) {
            saveLock.withLock {
                val pods = subscribed.value.mapNotNull { podcasts.value[it] }
                store.save(pods, episodes.value)
            }
        }
    }

    private val statesPending = AtomicBoolean(false)

    private fun saveStates() {
        if (!statesPending.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) {
            delay(1500)  // junta varios cambios seguidos en una sola escritura
            statesPending.set(false)
            store.saveStates(states.value)
        }
    }

    // ---------- Consultas ----------

    fun isSubscribed(feedUrl: String) = feedUrl in subscribed.value

    private fun findEpisode(key: String): Episode? {
        episodes.value.values.forEach { list -> list.firstOrNull { it.key == key }?.let { return it } }
        return null
    }

    fun trackFor(key: String): Track? {
        val e = findEpisode(key) ?: return null
        return e.toTrack(podcasts.value[e.feedUrl], states.value[key])
    }

    fun episode(key: String): Episode? = findEpisode(key)

    fun state(key: String): EpisodeState = states.value[key] ?: EpisodeState()

    /** Dónde empezar: donde te quedaste, salvo que ya lo terminaras. */
    fun startPosition(key: String): Long {
        val s = states.value[key] ?: return 0L
        return if (s.played) 0L else s.positionMs
    }

    fun newCount(feedUrl: String): Int {
        val p = podcasts.value[feedUrl] ?: return 0
        val st = states.value
        return episodes.value[feedUrl].orEmpty().count { it.published > p.lastOpened && st[it.key]?.played != true }
    }

    // ---------- Buscar y suscribirse ----------

    fun search(term: String) {
        val q = term.trim()
        if (q.isEmpty()) {
            searchResults = emptyList()
            searchError = null
            return
        }
        searching = true
        searchError = null
        scope.launch {
            try {
                val res = withContext(Dispatchers.IO) { PodcastApi.search(q) }
                searchResults = res
                if (res.isEmpty()) searchError = "No encontré podcasts con ese nombre"
            } catch (e: Exception) {
                searchError = "No hay conexión a internet"
            } finally {
                searching = false
            }
        }
    }

    /** Abre un podcast: si no tiene episodios cargados (o force), lee su feed. */
    fun open(feedUrl: String, hint: PodcastSearchResult? = null, force: Boolean = false) {
        if (hint != null && podcasts.value[feedUrl] == null) {
            podcasts.value = podcasts.value + (feedUrl to Podcast(feedUrl, hint.title, hint.author, hint.image))
        }
        if (!force && episodes.value[feedUrl] != null) return
        if (loadingFeeds[feedUrl] == true) return
        loadingFeeds[feedUrl] = true
        feedErrors.remove(feedUrl)
        scope.launch {
            try {
                val (p, eps) = withContext(Dispatchers.IO) { PodcastApi.fetchFeed(feedUrl) }
                mergeFeed(p, eps)
            } catch (e: HttpError) {
                feedErrors[feedUrl] = "El servidor del podcast respondió con un error (${e.code})"
            } catch (e: Exception) {
                feedErrors[feedUrl] = "No se pudo leer este podcast. Revisa tu conexión o el enlace."
            } finally {
                loadingFeeds.remove(feedUrl)
            }
        }
    }

    private fun mergeFeed(fresh: Podcast, eps: List<Episode>) {
        val prev = podcasts.value[fresh.feedUrl]
        val merged = fresh.copy(
            title = fresh.title.takeIf { it != "Podcast" } ?: prev?.title ?: fresh.title,
            image = fresh.image ?: prev?.image,
            author = fresh.author.ifEmpty { prev?.author ?: "" },
            lastOpened = prev?.lastOpened ?: 0L,
        )
        podcasts.value = podcasts.value + (fresh.feedUrl to merged)
        episodes.value = episodes.value + (fresh.feedUrl to eps)
        if (isSubscribed(fresh.feedUrl)) saveSubs()
    }

    fun subscribe(feedUrl: String) {
        if (isSubscribed(feedUrl)) return
        subscribed.value = listOf(feedUrl) + subscribed.value
        markOpened(feedUrl)
        if (episodes.value[feedUrl] == null) open(feedUrl)
        saveSubs()
        toast("Suscrito")
    }

    /** Suscribirse pegando el enlace RSS. */
    fun subscribeUrl(raw: String) {
        var url = raw.trim()
        if (url.isEmpty()) return
        if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://$url"
        if (isSubscribed(url)) {
            toast("Ya estás suscrito a ese podcast")
            return
        }
        loadingFeeds[url] = true
        scope.launch {
            try {
                val (p, eps) = withContext(Dispatchers.IO) { PodcastApi.fetchFeed(url) }
                if (eps.isEmpty()) {
                    toast("Ese enlace no tiene episodios de audio")
                    return@launch
                }
                mergeFeed(p, eps)
                subscribed.value = listOf(url) + subscribed.value
                markOpened(url)
                saveSubs()
                toast("Suscrito a ${p.title}")
            } catch (e: Exception) {
                toast("Ese enlace no es un podcast (RSS) válido")
            } finally {
                loadingFeeds.remove(url)
            }
        }
    }

    fun unsubscribe(feedUrl: String) {
        subscribed.value = subscribed.value - feedUrl
        // Borra los episodios descargados de este podcast
        val keys = episodes.value[feedUrl].orEmpty().map { it.key }.toSet()
        var st = states.value
        keys.forEach { k ->
            st[k]?.file?.let { File(it).delete() }
            st = st - k
        }
        states.value = st
        saveStates()
        saveSubs()
        toast("Suscripción cancelada")
    }

    fun markOpened(feedUrl: String) {
        val p = podcasts.value[feedUrl] ?: return
        podcasts.value = podcasts.value + (feedUrl to p.copy(lastOpened = System.currentTimeMillis()))
        if (isSubscribed(feedUrl)) saveSubs()
    }

    fun refreshAll(silent: Boolean = false) {
        if (refreshing) return
        val feeds = subscribed.value
        if (feeds.isEmpty()) return
        refreshing = true
        scope.launch {
            var newOnes = 0
            var failed = 0
            for (f in feeds) {
                try {
                    val before = episodes.value[f].orEmpty().map { it.key }.toSet()
                    val (p, eps) = withContext(Dispatchers.IO) { PodcastApi.fetchFeed(f) }
                    newOnes += eps.count { it.key !in before }
                    mergeFeed(p, eps)
                } catch (e: Exception) {
                    failed++
                }
            }
            refreshing = false
            if (!silent) {
                toast(
                    when {
                        failed == feeds.size -> "No se pudieron actualizar los podcasts"
                        newOnes > 0 -> if (newOnes == 1) "1 episodio nuevo" else "$newOnes episodios nuevos"
                        else -> "No hay episodios nuevos"
                    }
                )
            }
        }
    }

    // ---------- Progreso ----------

    /** Guarda dónde vas. Si faltan menos de 30 s (o el 3 %), lo marca como escuchado. */
    fun savePosition(key: String, positionMs: Long, durationMs: Long) {
        if (findEpisode(key) == null) return
        val cur = states.value[key] ?: EpisodeState()
        val nearEnd = durationMs > 0 && positionMs >= durationMs - maxOf(30_000L, durationMs / 33)
        val next = if (nearEnd) cur.copy(played = true, positionMs = 0L)
        else cur.copy(positionMs = positionMs.coerceAtLeast(0L))
        if (next != cur) {
            states.value = states.value + (key to next)
            saveStates()
        }
    }

    fun setPlayed(key: String, played: Boolean) {
        val cur = states.value[key] ?: EpisodeState()
        states.value = states.value + (key to cur.copy(played = played, positionMs = 0L))
        saveStates()
    }

    // ---------- Descargas ----------

    private fun podcastDir(): File =
        File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "Podcasts").apply { mkdirs() }

    fun download(key: String) {
        val e = findEpisode(key) ?: return
        if (downloads[key] == DlState.Downloading) return
        val ext = e.audioUrl.substringBefore('?').substringAfterLast('.', "mp3").lowercase()
            .takeIf { it.length in 2..4 && it.all { c -> c.isLetterOrDigit() } } ?: "mp3"
        val name = key.removePrefix("pod:") + "." + ext
        val target = File(podcastDir(), name)
        if (target.exists()) target.delete()
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val dlId = try {
            val req = DownloadManager.Request(Uri.parse(e.audioUrl))
                .setTitle(e.title)
                .setDescription(podcasts.value[e.feedUrl]?.title ?: "Podcast")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationInExternalFilesDir(ctx, null, "Podcasts/$name")
            dm.enqueue(req)
        } catch (ex: Exception) {
            toast("No se pudo iniciar la descarga")
            return
        }
        downloads[key] = DlState.Downloading
        scope.launch {
            var tries = 0
            while (tries++ < 2400) {   // hasta 1 hora
                delay(1500)
                val status = withContext(Dispatchers.IO) {
                    try {
                        dm.query(DownloadManager.Query().setFilterById(dlId))?.use { c ->
                            if (c.moveToFirst()) c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) else -1
                        } ?: -1
                    } catch (_: Exception) {
                        -1
                    }
                }
                if (status == DownloadManager.STATUS_SUCCESSFUL) {
                    downloads[key] = DlState.Done
                    val cur = states.value[key] ?: EpisodeState()
                    states.value = states.value + (key to cur.copy(file = target.absolutePath))
                    saveStates()
                    toast("Episodio descargado")
                    return@launch
                }
                if (status == DownloadManager.STATUS_FAILED || status == -1) {
                    downloads[key] = DlState.Failed
                    toast("Falló la descarga del episodio")
                    return@launch
                }
            }
            downloads.remove(key)
        }
    }

    fun deleteDownload(key: String) {
        val cur = states.value[key] ?: return
        cur.file?.let { File(it).delete() }
        states.value = states.value + (key to cur.copy(file = null))
        downloads.remove(key)
        saveStates()
        toast("Descarga borrada")
    }

    fun isDownloaded(key: String): Boolean = states.value[key]?.file?.let { File(it).exists() } == true
}
