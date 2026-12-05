package com.saulpichardo.sonora

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.app.DownloadManager
import android.content.pm.PackageManager
import android.os.Environment
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.saulpichardo.sonora.data.Backup
import com.saulpichardo.sonora.data.FAV_ID
import com.saulpichardo.sonora.data.HttpError
import com.saulpichardo.sonora.data.Jamendo
import com.saulpichardo.sonora.data.JamendoTrack
import com.saulpichardo.sonora.data.LyricLine
import com.saulpichardo.sonora.data.M3u
import com.saulpichardo.sonora.data.Spotify
import com.saulpichardo.sonora.data.Stats
import com.saulpichardo.sonora.data.TagOverride
import com.saulpichardo.sonora.data.displayName
import com.saulpichardo.sonora.data.isEpisodeId
import com.saulpichardo.sonora.data.matchTrack
import com.saulpichardo.sonora.data.parseLrc
import com.saulpichardo.sonora.data.LibraryRepository
import com.saulpichardo.sonora.data.LibraryState
import com.saulpichardo.sonora.data.Playlist
import com.saulpichardo.sonora.data.ScanState
import com.saulpichardo.sonora.data.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.random.Random

sealed interface Screen {
    data object Home : Screen
    data object Search : Screen
    data object Library : Screen
    data object Wrapped : Screen
    data object Settings : Screen
    data object Equalizer : Screen
    data class Smart(val kind: String) : Screen
    data class ArtistDetail(val key: String) : Screen
    data class AlbumDetail(val key: String) : Screen
    data class PlaylistDetail(val id: String) : Screen
    data object Podcasts : Screen
    data class PodcastDetail(val feedUrl: String) : Screen
}

enum class LibSection(val label: String) { Playlists("Playlists"), Albums("Álbumes"), Songs("Canciones"), Artists("Artistas") }

data class SpotifyResult(val name: String, val total: Int, val matched: Int, val missing: List<String>, val playlistId: String?)

enum class DlState { Downloading, Done, Failed }

data class PlayerState(
    val currentId: String? = null,
    val isPlaying: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val durationMs: Long = 0L,
    val upNext: List<Pair<Int, String>> = emptyList(),
    val context: String = "",
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val ctx: Application = app
    private val repo = LibraryRepository(app)
    private val prefs = app.getSharedPreferences("sonora", Context.MODE_PRIVATE)

    val library = MutableStateFlow(LibraryState())
    val playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val folders = MutableStateFlow<List<String>>(emptyList())
    val scan = MutableStateFlow<ScanState?>(null)
    val player = MutableStateFlow(PlayerState())
    val position = MutableStateFlow(0L)
    val darkPref = MutableStateFlow(if (prefs.contains("dark")) prefs.getBoolean("dark", true) else null)

    // Navegación
    val stack = mutableStateListOf<Screen>(Screen.Home)
    var libSection by mutableStateOf(LibSection.Playlists)
    var albumSort by mutableStateOf(prefs.getString("albumSort", "A-Z") ?: "A-Z")
    var songSort by mutableStateOf(prefs.getString("songSort", "A-Z") ?: "A-Z")
    var searchJamendo by mutableStateOf(false)

    // Extras
    val stats = Stats.data
    var sleepLabel by mutableStateOf<String?>(null)
    var speed by mutableStateOf(prefs.getFloat("speed", 1f))
    var spotifyId by mutableStateOf(prefs.getString("spId", "") ?: "")
    var spotifySecret by mutableStateOf(prefs.getString("spSecret", "") ?: "")
    var jamendoId by mutableStateOf(prefs.getString("jmId", "") ?: "")
    var spotifyBusy by mutableStateOf(false)
    var spotifyResult by mutableStateOf<SpotifyResult?>(null)
    var jamendoBusy by mutableStateOf(false)
    var jamendoError by mutableStateOf<String?>(null)
    var jamendoResults by mutableStateOf<List<JamendoTrack>>(emptyList())
    val downloads = mutableStateMapOf<String, DlState>()
    var iconChoice by mutableStateOf(prefs.getString("icon", "LauncherDefault") ?: "LauncherDefault")
    private var rawTracks: List<Track> = emptyList()
    private var overrides: Map<String, TagOverride> = emptyMap()
    private var lastScan = 0L
    var nowPlaying by mutableStateOf(false)
    var query by mutableStateOf("")
    var podcastQuery by mutableStateOf("")

    val podcasts = PodcastManager(app, viewModelScope) { msg -> toast(msg) }

    /** Una canción de la biblioteca o un episodio de podcast. */
    fun trackFor(id: String): Track? = library.value.byId[id] ?: if (isEpisodeId(id)) podcasts.trackFor(id) else null

    private var lastPodcastId: String? = null
    private var lastPodcastPos = 0L
    private var lastPodcastDur = 0L

    private var controller: MediaController? = null
    private val controllerFuture: ListenableFuture<MediaController>
    private var restored = false
    private var shuffleOn = prefs.getBoolean("shuffle", false)
    private var originalOrder: List<String> =
        prefs.getString("orig", null)?.split('\n')?.filter { it.isNotEmpty() } ?: emptyList()
    private var contextName = prefs.getString("ctx", "") ?: ""
    private var scanJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            syncPlayer(saveQueue = events.contains(Player.EVENT_TIMELINE_CHANGED))
        }

        override fun onPlayerError(error: PlaybackException) {
            toast("No se pudo reproducir esta canción")
        }
    }

    init {
        Engine.init(app)
        Stats.init(app)
        viewModelScope.launch {
            val snap = withContext(Dispatchers.IO) { repo.load() }
            overrides = withContext(Dispatchers.IO) { repo.loadOverrides() }
            var pls = withContext(Dispatchers.IO) { repo.loadPlaylists() }
            if (pls.none { it.id == FAV_ID }) {
                pls = listOf(Playlist(FAV_ID, "Tus me gusta", emptyList(), System.currentTimeMillis())) + pls
            }
            playlists.value = pls
            folders.value = snap.folders
            podcasts.load()  // antes de restaurar la cola, por si quedó un episodio sonando
            setTracks(snap.tracks)
            maybeRestore()
            rescan(silent = true)
        }

        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(app, token).buildAsync()
        controllerFuture.addListener({
            try {
                val c = controllerFuture.get()
                controller = c
                c.addListener(listener)
                syncPlayer(saveQueue = false)
                maybeRestore()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }, ContextCompat.getMainExecutor(app))

        // Actualiza la barra de progreso
        viewModelScope.launch {
            var tick = 0
            while (isActive) {
                controller?.let { c ->
                    position.value = c.currentPosition
                    val curId = c.currentMediaItem?.mediaId
                    if (isEpisodeId(curId)) {
                        lastPodcastPos = c.currentPosition
                        if (c.duration > 0) lastPodcastDur = c.duration
                    }
                    if (restored && c.isPlaying && ++tick % 10 == 0) {
                        prefs.edit().putLong("pos", c.currentPosition).apply()
                        // Recuerda dónde vas en el episodio (cada 5 s)
                        if (curId != null && isEpisodeId(curId)) podcasts.savePosition(curId, c.currentPosition, c.duration)
                    }
                }
                delay(500)
            }
        }
    }

    override fun onCleared() {
        controller?.removeListener(listener)
        MediaController.releaseFuture(controllerFuture)
        super.onCleared()
    }

    private fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

    // ---------- Navegación ----------

    fun navigate(s: Screen) {
        if (stack.lastOrNull() != s) stack.add(s)
    }

    fun selectTab(s: Screen) {
        stack.clear()
        stack.add(s)
    }

    fun back(): Boolean {
        if (stack.size > 1) {
            stack.removeAt(stack.lastIndex)
            return true
        }
        return false
    }

    fun toggleTheme(currentlyDark: Boolean) {
        val v = !currentlyDark
        prefs.edit().putBoolean("dark", v).apply()
        darkPref.value = v
    }

    // ---------- Biblioteca ----------

    fun addFolder(uri: Uri) {
        try {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {
        }
        val s = uri.toString()
        if (s !in folders.value) folders.value = folders.value + s
        rescan()
    }

    fun removeFolder(folder: String) {
        try {
            ctx.contentResolver.releasePersistableUriPermission(Uri.parse(folder), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {
        }
        scanJob?.cancel()
        scan.value = null
        val fs = folders.value - folder
        folders.value = fs
        val tracks = rawTracks.filter { it.root != folder }
        viewModelScope.launch {
            setTracks(tracks)
            saveLibrary(fs, tracks)
            pruneQueue()
        }
        toast("Carpeta quitada")
    }

    private var libGeneration = 0

    /**
     * Organiza la biblioteca (ordenar, agrupar álbumes y artistas) en un hilo aparte
     * para que la app no se trabe con bibliotecas grandes.
     */
    private suspend fun setTracks(raw: List<Track>) {
        rawTracks = raw
        val gen = ++libGeneration
        val ov = overrides
        val state = withContext(Dispatchers.Default) { LibraryState(repo.applyOverrides(raw, ov), loaded = true) }
        if (gen == libGeneration) library.value = state
    }

    private val saveLock = Mutex()

    /** Guarda la biblioteca solo si las carpetas no cambiaron mientras tanto (p. ej. al quitar una). */
    private suspend fun saveLibrary(fs: List<String>, tracks: List<Track>) = withContext(Dispatchers.IO) {
        saveLock.withLock {
            if (folders.value == fs) repo.save(fs, tracks)
        }
    }

    /**
     * Si una canción se movió o se renombró, su id (la ruta) cambia. La reconoce por tamaño y
     * duración y pasa sus playlists, estadísticas y cambios manuales al id nuevo.
     */
    private fun migrateMovedTracks(before: List<Track>, after: List<Track>) {
        val oldIds = before.mapTo(HashSet()) { it.id }
        val newIds = after.mapTo(HashSet()) { it.id }
        fun key(t: Track) = "${t.size}|${t.durationMs}"
        val gone = before.filter { it.id !in newIds && it.size > 0 }.groupBy(::key)
        val fresh = after.filter { it.id !in oldIds && it.size > 0 }.groupBy(::key)
        val ids = HashMap<String, String>()
        gone.forEach { (k, olds) ->
            val news = fresh[k]
            // Solo si no hay duda: una canción que se fue y una que llegó con el mismo tamaño y duración
            if (olds.size == 1 && news != null && news.size == 1) ids[olds[0].id] = news[0].id
        }
        if (ids.isEmpty()) return

        playlists.value = playlists.value.map { p ->
            if (p.trackIds.none { it in ids }) p
            else p.copy(trackIds = p.trackIds.map { ids[it] ?: it }.distinct())
        }
        savePlaylists()
        Stats.remap(ids)
        if (overrides.keys.any { it in ids }) {
            overrides = overrides.mapKeys { (k, _) -> ids[k] ?: k }
            val snapshot = overrides
            viewModelScope.launch(Dispatchers.IO) { repo.saveOverrides(snapshot) }
        }
    }

    /** Al volver a la app, busca música nueva (como máximo cada 2 minutos). */
    fun onResume() {
        if (library.value.loaded && System.currentTimeMillis() - lastScan > 120_000 && scanJob?.isActive != true) {
            rescan(silent = true)
        }
    }

    fun rescan(silent: Boolean = false) {
        scanJob?.cancel()
        val fs = folders.value
        lastScan = System.currentTimeMillis()
        scanJob = viewModelScope.launch {
            if (!silent || fs.isNotEmpty()) scan.value = ScanState(0, 0, "")
            val before = rawTracks
            try {
                val result = withContext(Dispatchers.IO) {
                    repo.scan(fs, before, { !isActive }) { d, t, n -> scan.value = ScanState(d, t, n) }
                }
                if (folders.value != fs) return@launch  // cambiaron las carpetas mientras tanto
                migrateMovedTracks(before, result)
                saveLibrary(fs, result)
                setTracks(result)
                scan.value = null
                pruneQueue()
                val usedCovers = HashSet<String>()
                result.forEach { t -> t.cover?.let { usedCovers.add(it) } }
                overrides.values.forEach { o -> o.cover?.let { usedCovers.add(it) } }
                withContext(Dispatchers.IO) { repo.pruneCovers(usedCovers) }
                val added = result.size - before.size
                when {
                    !silent && fs.isNotEmpty() -> toast("${result.size} canciones en tu biblioteca")
                    added > 0 -> toast("$added canciones nuevas")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                scan.value = null
                toast("No se pudo leer la carpeta")
            }
        }
    }

    // ---------- Playlists ----------

    private fun savePlaylists() {
        viewModelScope.launch(Dispatchers.IO) { repo.savePlaylists(playlists.value) }
    }

    fun isFav(id: String): Boolean =
        playlists.value.firstOrNull { it.id == FAV_ID }?.trackIds?.contains(id) == true

    fun toggleFav(id: String) {
        var added = false
        val now = System.currentTimeMillis()
        playlists.value = playlists.value.map { p ->
            if (p.id != FAV_ID) p
            else if (id in p.trackIds) p.copy(trackIds = p.trackIds - id, updated = now)
            else {
                added = true
                p.copy(trackIds = listOf(id) + p.trackIds, updated = now)
            }
        }
        savePlaylists()
        toast(if (added) "Añadida a Tus me gusta" else "Quitada de Tus me gusta")
    }

    fun createPlaylist(name: String): String {
        val id = "pl_" + System.currentTimeMillis().toString(36) + Random.nextInt(1000)
        playlists.value = playlists.value + Playlist(id, name, emptyList(), System.currentTimeMillis())
        savePlaylists()
        return id
    }

    fun addToPlaylist(playlistId: String, ids: List<String>, quiet: Boolean = false) {
        var added = 0
        var name = ""
        playlists.value = playlists.value.map { p ->
            if (p.id != playlistId) p
            else {
                val fresh = ids.distinct().filter { it !in p.trackIds }
                added = fresh.size
                name = p.name
                p.copy(trackIds = p.trackIds + fresh, updated = System.currentTimeMillis())
            }
        }
        savePlaylists()
        if (!quiet) toast(if (added > 0) "Añadido a $name" else "Ya estaba en $name")
    }

    fun removeFromPlaylist(playlistId: String, trackId: String) {
        playlists.value = playlists.value.map { p ->
            if (p.id == playlistId) p.copy(trackIds = p.trackIds - trackId, updated = System.currentTimeMillis()) else p
        }
        savePlaylists()
        toast("Quitada de la playlist")
    }

    fun renamePlaylist(playlistId: String, name: String) {
        playlists.value = playlists.value.map { if (it.id == playlistId) it.copy(name = name) else it }
        savePlaylists()
    }

    fun deletePlaylist(playlistId: String) {
        playlists.value = playlists.value.filter { it.id != playlistId }
        savePlaylists()
        toast("Playlist eliminada")
    }

    // ---------- Reproducción ----------

    /**
     * Reproduce una lista. start = -1 empieza por la primera (o una al azar si el aleatorio está activo).
     * shuffle = null respeta el modo aleatorio actual.
     */
    fun playTracks(list: List<Track>, start: Int, shuffle: Boolean?, ctxName: String) {
        if (list.isEmpty()) return
        val c = controller ?: run { toast("El reproductor se está iniciando…"); return }
        if (shuffle != null) setShuffleFlag(shuffle)
        originalOrder = list.map { it.id }
        val s = when {
            start in list.indices -> start
            shuffleOn -> Random.nextInt(list.size)
            else -> 0
        }
        val order = if (shuffleOn) listOf(list[s]) + list.filterIndexed { i, _ -> i != s }.shuffled() else list
        contextName = ctxName
        prefs.edit()
            .putString("ctx", ctxName)
            .putString("orig", originalOrder.joinToString("\n"))
            .apply()
        c.setMediaItems(order.map { it.toMediaItem() }, if (shuffleOn) 0 else s, 0L)
        c.prepare()
        c.play()
    }

    /** Reproduce un episodio desde donde te quedaste. */
    fun playEpisode(key: String) {
        val t = podcasts.trackFor(key) ?: return
        val c = controller ?: run { toast("El reproductor se está iniciando…"); return }
        originalOrder = listOf(t.id)
        contextName = t.artist
        prefs.edit()
            .putString("ctx", contextName)
            .putString("orig", t.id)
            .apply()
        c.setMediaItems(listOf(t.toMediaItem()), 0, podcasts.startPosition(key))
        c.prepare()
        c.play()
    }

    /** Añade un episodio justo después de lo que suena. */
    fun queueEpisode(key: String) {
        val t = podcasts.trackFor(key) ?: return
        playNext(listOf(t))
    }

    /** Adelanta o atrasa (para podcasts: −10 s / +30 s). */
    fun seekBy(deltaMs: Long) {
        val c = controller ?: return
        val dur = c.duration
        var target = (c.currentPosition + deltaMs).coerceAtLeast(0L)
        if (dur > 0 && dur != C.TIME_UNSET) target = target.coerceAtMost(dur - 1000L).coerceAtLeast(0L)
        c.seekTo(target)
        position.value = target
    }

    fun playNext(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val c = controller ?: return
        if (c.mediaItemCount == 0) {
            playTracks(tracks, 0, null, "")
            return
        }
        c.addMediaItems(c.currentMediaItemIndex + 1, tracks.map { it.toMediaItem() })
        val cur = c.currentMediaItem?.mediaId
        val i = originalOrder.indexOf(cur)
        if (i >= 0) {
            originalOrder = originalOrder.take(i + 1) + tracks.map { it.id } + originalOrder.drop(i + 1)
        }
        toast(if (tracks.size == 1) "Sonará a continuación" else "${tracks.size} canciones sonarán a continuación")
    }

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) {
            c.pause()
        } else {
            if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition(0)
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun next() {
        controller?.seekToNext()
    }

    fun previous() {
        controller?.seekToPrevious()
    }

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
        position.value = ms
    }

    fun jumpTo(index: Int) {
        val c = controller ?: return
        if (index in 0 until c.mediaItemCount) {
            c.seekToDefaultPosition(index)
            c.play()
        }
    }

    fun cycleRepeat() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        toast(
            when (c.repeatMode) {
                Player.REPEAT_MODE_ALL -> "Repetir todo"
                Player.REPEAT_MODE_ONE -> "Repetir esta canción"
                else -> "Repetir desactivado"
            }
        )
    }

    private fun setShuffleFlag(on: Boolean) {
        shuffleOn = on
        prefs.edit().putBoolean("shuffle", on).apply()
    }

    /** Activa/desactiva el aleatorio reordenando la cola sin cortar la canción actual. */
    fun toggleShuffle() {
        setShuffleFlag(!shuffleOn)
        val c = controller
        if (c != null && c.mediaItemCount > 1) {
            val n = c.mediaItemCount
            val ci = c.currentMediaItemIndex
            val currentId = c.getMediaItemAt(ci).mediaId
            val byId = library.value.byId
            val before: List<String>
            val after: List<String>
            if (shuffleOn) {
                before = emptyList()
                after = (0 until n).filter { it != ci }.map { c.getMediaItemAt(it).mediaId }.shuffled()
            } else {
                val orig = originalOrder.filter { byId.containsKey(it) || isEpisodeId(it) }
                val idx = orig.indexOf(currentId)
                if (idx >= 0) {
                    before = orig.take(idx)
                    after = orig.drop(idx + 1)
                } else {
                    before = emptyList()
                    after = (0 until n).filter { it != ci }.map { c.getMediaItemAt(it).mediaId }
                }
            }
            if (ci + 1 < n) c.removeMediaItems(ci + 1, n)
            if (ci > 0) c.removeMediaItems(0, ci)
            val beforeItems = before.mapNotNull { trackFor(it)?.toMediaItem() }
            val afterItems = after.mapNotNull { trackFor(it)?.toMediaItem() }
            if (beforeItems.isNotEmpty()) c.addMediaItems(0, beforeItems)
            if (afterItems.isNotEmpty()) c.addMediaItems(afterItems)
        }
        toast(if (shuffleOn) "Aleatorio activado" else "Aleatorio desactivado")
        syncPlayer(saveQueue = true)
    }

    private fun pruneQueue() {
        val c = controller ?: return
        val byId = library.value.byId
        for (i in c.mediaItemCount - 1 downTo 0) {
            val id = c.getMediaItemAt(i).mediaId
            if (!isEpisodeId(id) && !byId.containsKey(id)) c.removeMediaItem(i)
        }
    }

    private fun syncPlayer(saveQueue: Boolean) {
        val c = controller ?: return
        val n = c.mediaItemCount
        val idx = c.currentMediaItemIndex
        val cur = if (n > 0) c.currentMediaItem?.mediaId else null
        val up = ArrayList<Pair<Int, String>>()
        var i = idx + 1
        while (i < n && up.size < 50) {
            up.add(i to c.getMediaItemAt(i).mediaId)
            i++
        }
        val dur = c.duration.let { if (it == C.TIME_UNSET || it < 0) 0L else it }
        player.value = PlayerState(cur, c.isPlaying, shuffleOn, c.repeatMode, dur, up, contextName)
        position.value = c.currentPosition

        // Podcasts: guarda el progreso al pausar y al pasar a otra cosa
        val prevPod = lastPodcastId
        if (prevPod != null && prevPod != cur) {
            podcasts.savePosition(prevPod, lastPodcastPos, lastPodcastDur)
        }
        if (isEpisodeId(cur)) {
            if (cur != prevPod) {
                lastPodcastPos = c.currentPosition
                lastPodcastDur = dur
            }
            if (!c.isPlaying && cur != null) {
                podcasts.savePosition(cur, c.currentPosition, if (dur > 0) dur else lastPodcastDur)
            }
            lastPodcastId = cur
        } else {
            lastPodcastId = null
        }

        if (restored) {
            val e = prefs.edit()
                .putString("cur", cur)
                .putLong("pos", c.currentPosition)
                .putInt("repeat", c.repeatMode)
            if (saveQueue) e.putString("queue", (0 until n).joinToString("\n") { c.getMediaItemAt(it).mediaId })
            e.apply()
        }
    }

    /** Recupera la cola y la canción donde te quedaste la última vez. */
    private fun maybeRestore() {
        val c = controller ?: return
        if (restored || !library.value.loaded) return
        restored = true
        c.setPlaybackSpeed(speed)
        if (c.mediaItemCount > 0) {
            syncPlayer(saveQueue = false)
            return
        }
        c.repeatMode = prefs.getInt("repeat", Player.REPEAT_MODE_OFF)
        val byId = library.value.byId
        val items = prefs.getString("queue", null)?.split('\n')
            ?.mapNotNull { id -> byId[id] ?: if (isEpisodeId(id)) podcasts.trackFor(id) else null } ?: emptyList()
        if (items.isEmpty()) {
            syncPlayer(saveQueue = false)
            return
        }
        val curId = prefs.getString("cur", null)
        val idx = items.indexOfFirst { it.id == curId }.coerceAtLeast(0)
        c.setMediaItems(items.map { it.toMediaItem() }, idx, prefs.getLong("pos", 0L))
        c.prepare()
    }

    // ---------- Temporizador y velocidad ----------

    /** minutes: 0 = apagar, -1 = al terminar la canción. */
    fun setSleep(minutes: Int) {
        when {
            minutes == 0 -> {
                Engine.sleepAt.value = null
                Engine.sleepEndOfTrack.value = false
                toast("Temporizador apagado")
            }
            minutes < 0 -> {
                Engine.sleepAt.value = null
                Engine.sleepEndOfTrack.value = true
                toast("Se detendrá al terminar esta canción")
            }
            else -> {
                Engine.sleepEndOfTrack.value = false
                Engine.sleepAt.value = System.currentTimeMillis() + minutes * 60_000L
                toast("Se detendrá en $minutes min")
            }
        }
    }

    fun applySpeed(v: Float) {
        speed = v
        prefs.edit().putFloat("speed", v).apply()
        controller?.setPlaybackSpeed(v)
    }

    fun setAlbumSortMode(v: String) {
        albumSort = v
        prefs.edit().putString("albumSort", v).apply()
    }

    fun setSongSortMode(v: String) {
        songSort = v
        prefs.edit().putString("songSort", v).apply()
    }

    // ---------- Editar información ----------

    fun editTags(id: String, title: String, artist: String, album: String, coverUri: Uri?) {
        val raw = rawTracks.firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            val newCover = if (coverUri != null) withContext(Dispatchers.IO) { repo.importCover(coverUri) } else null
            val o = TagOverride(
                title = title.trim().takeIf { it.isNotEmpty() && it != raw.title },
                artist = artist.trim().takeIf { it.isNotEmpty() && it != raw.artist },
                album = album.trim().takeIf { it.isNotEmpty() && it != raw.album },
                cover = newCover ?: overrides[id]?.cover,
            )
            overrides = if (o == TagOverride()) overrides - id else overrides + (id to o)
            val snapshot = overrides
            withContext(Dispatchers.IO) { repo.saveOverrides(snapshot) }
            setTracks(rawTracks)
            toast("Información actualizada")
        }
    }

    fun resetTags(id: String) {
        overrides = overrides - id
        val snapshot = overrides
        viewModelScope.launch(Dispatchers.IO) { repo.saveOverrides(snapshot) }
        viewModelScope.launch { setTracks(rawTracks) }
        toast("Se restauró la información original")
    }

    fun hasOverride(id: String) = overrides.containsKey(id)

    // ---------- Ordenar playlist ----------

    fun movePlaylistItem(playlistId: String, from: Int, to: Int) {
        playlists.value = playlists.value.map { p ->
            if (p.id != playlistId || from !in p.trackIds.indices || to !in p.trackIds.indices) p
            else {
                val l = p.trackIds.toMutableList()
                val item = l.removeAt(from)
                l.add(to, item)
                p.copy(trackIds = l, updated = System.currentTimeMillis())
            }
        }
        savePlaylists()
    }

    // ---------- Archivos: .m3u y copia de seguridad ----------

    private suspend fun writeText(uri: Uri, text: String): Boolean = withContext(Dispatchers.IO) {
        try {
            ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } != null
        } catch (e: Exception) {
            false
        }
    }

    private suspend fun readText(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
        } catch (e: Exception) {
            null
        }
    }

    fun exportM3u(playlistId: String, uri: Uri) {
        val pl = playlists.value.firstOrNull { it.id == playlistId } ?: return
        val text = M3u.export(pl.trackIds.mapNotNull { library.value.byId[it] })
        viewModelScope.launch { toast(if (writeText(uri, text)) "Playlist exportada" else "No se pudo exportar") }
    }

    fun importM3u(uri: Uri) {
        viewModelScope.launch {
            val text = readText(uri) ?: return@launch toast("No se pudo leer el archivo")
            val (found, missing) = M3u.import(text, library.value)
            if (found.isEmpty()) {
                toast("No encontré esas canciones en tu biblioteca")
                return@launch
            }
            val name = displayName(ctx, uri)?.substringBeforeLast('.') ?: "Playlist importada"
            val id = createPlaylist(name)
            addToPlaylist(id, found.map { it.id }, quiet = true)
            toast("${found.size} canciones importadas" + if (missing.isNotEmpty()) " · ${missing.size} no encontradas" else "")
        }
    }

    fun exportBackup(uri: Uri) {
        val text = Backup.export(library.value, playlists.value, Stats.data.value, overrides)
        viewModelScope.launch { toast(if (writeText(uri, text)) "Copia de seguridad guardada" else "No se pudo guardar la copia") }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            try {
                val text = readText(uri) ?: throw IllegalStateException()
                val r = Backup.import(text, library.value)
                val merged = playlists.value.associateBy { it.id }.toMutableMap()
                r.playlists.forEach { merged[it.id] = it }
                playlists.value = merged.values.toList()
                savePlaylists()
                r.stats?.let { Stats.replace(it) }
                if (r.overrides.isNotEmpty()) {
                    overrides = overrides + r.overrides
                    val snapshot = overrides
                    withContext(Dispatchers.IO) { repo.saveOverrides(snapshot) }
                    setTracks(rawTracks)
                }
                toast("Copia restaurada: ${r.playlists.size} playlists")
            } catch (e: Exception) {
                toast("Ese archivo no es una copia de Sonora")
            }
        }
    }

    // ---------- Spotify ----------

    fun saveSpotifyKeys(id: String, secret: String) {
        spotifyId = id.trim()
        spotifySecret = secret.trim()
        prefs.edit().putString("spId", spotifyId).putString("spSecret", spotifySecret).apply()
    }

    fun importSpotify(link: String) {
        val pid = Spotify.playlistId(link)
        if (pid == null) {
            toast("No encontré una playlist en ese enlace")
            return
        }
        val id = spotifyId
        val secret = spotifySecret
        if (id.isBlank() || secret.isBlank()) {
            toast("Primero agrega tus claves de Spotify en Ajustes")
            return
        }
        spotifyBusy = true
        viewModelScope.launch {
            try {
                val imp = withContext(Dispatchers.IO) { Spotify.fetchPlaylist(id, secret, pid) }
                val lib = library.value
                val found = ArrayList<Track>()
                val missing = ArrayList<String>()
                imp.tracks.forEach { (name, artists) ->
                    val m = matchTrack(lib, name, artists)
                    if (m != null) found.add(m) else missing.add(artists.joinToString(", ") + " — " + name)
                }
                val unique = found.distinctBy { it.id }
                val newId = if (unique.isNotEmpty()) {
                    val plId = createPlaylist(imp.name)
                    addToPlaylist(plId, unique.map { it.id }, quiet = true)
                    plId
                } else {
                    null
                }
                spotifyResult = SpotifyResult(imp.name, imp.tracks.size, unique.size, missing, newId)
            } catch (e: HttpError) {
                toast(
                    when (e.code) {
                        400, 401 -> "Tus claves de Spotify no son válidas"
                        403, 404 -> "Spotify no permite leer esa playlist. Las playlists creadas por Spotify están bloqueadas para apps nuevas: prueba con una hecha por un usuario."
                        else -> "Error de Spotify (${e.code})"
                    }
                )
            } catch (e: Exception) {
                toast("No se pudo conectar con Spotify")
            } finally {
                spotifyBusy = false
            }
        }
    }

    // ---------- Jamendo ----------

    fun saveJamendoId(id: String) {
        jamendoId = id.trim()
        prefs.edit().putString("jmId", jamendoId).apply()
    }

    fun jamendoSearch(query: String) {
        val id = jamendoId
        if (id.isBlank()) {
            jamendoError = "Agrega tu Client ID de Jamendo en Ajustes → Integraciones para descargar música gratis."
            return
        }
        jamendoBusy = true
        jamendoError = null
        viewModelScope.launch {
            try {
                val res = withContext(Dispatchers.IO) { Jamendo.search(id, query) }
                jamendoResults = res
                if (res.isEmpty()) jamendoError = "Sin resultados"
            } catch (e: HttpError) {
                jamendoError = "Tu Client ID de Jamendo no es válido"
            } catch (e: Exception) {
                jamendoError = "No hay conexión a internet"
            } finally {
                jamendoBusy = false
            }
        }
    }

    fun downloadJamendo(t: JamendoTrack) {
        if (downloads[t.id] == DlState.Downloading) return
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val safe = "${t.artist} - ${t.name}".replace(Regex("[\\\\/:*?\"<>|]"), "_").take(100)
        val dlId = try {
            val req = DownloadManager.Request(Uri.parse(t.download))
                .setTitle(t.name)
                .setDescription(t.artist)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(ctx, Environment.DIRECTORY_MUSIC, "Jamendo/$safe.mp3")
            dm.enqueue(req)
        } catch (e: Exception) {
            toast("No se pudo iniciar la descarga")
            return
        }
        downloads[t.id] = DlState.Downloading
        viewModelScope.launch {
            if (t.image.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    try {
                        val bytes = java.net.URL(t.image).openStream().use { it.readBytes() }
                        java.io.File(repo.downloadsDir(), "$safe.jpg").writeBytes(bytes)
                    } catch (_: Exception) {
                    }
                }
            }
            var finished = false
            var tries = 0
            while (!finished && tries++ < 800) {
                delay(1500)
                val status = withContext(Dispatchers.IO) {
                    try {
                        dm.query(DownloadManager.Query().setFilterById(dlId))?.use { c ->
                            if (c.moveToFirst()) c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) else -1
                        } ?: -1
                    } catch (e: Exception) {
                        -1
                    }
                }
                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        finished = true
                        downloads[t.id] = DlState.Done
                        toast("“${t.name}” ya está en tu biblioteca")
                        rescan(silent = true)
                    }
                    DownloadManager.STATUS_FAILED, -1 -> {
                        finished = true
                        downloads[t.id] = DlState.Failed
                        toast("Falló la descarga de “${t.name}”")
                    }
                }
            }
        }
    }

    // ---------- Ícono de la app ----------

    fun setIcon(name: String) {
        val all = listOf("LauncherDefault", "LauncherPurple", "LauncherOrange", "LauncherLight")
        if (name !in all) return
        val pm = ctx.packageManager
        val pkg = ctx.packageName
        try {
            pm.setComponentEnabledSetting(
                ComponentName(pkg, "com.saulpichardo.sonora.$name"),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            all.filter { it != name }.forEach { n ->
                pm.setComponentEnabledSetting(
                    ComponentName(pkg, "com.saulpichardo.sonora.$n"),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
            iconChoice = name
            prefs.edit().putString("icon", name).apply()
            toast("Ícono cambiado. Puede tardar unos segundos en verse.")
        } catch (e: Exception) {
            toast("No se pudo cambiar el ícono")
        }
    }

    // ---------- Letras ----------

    suspend fun loadLyrics(t: Track): List<LyricLine>? = withContext(Dispatchers.IO) {
        val u = t.lyrics ?: return@withContext null
        try {
            ctx.contentResolver.openInputStream(Uri.parse(u))?.use { parseLrc(it.readBytes().decodeToString()) }
        } catch (e: Exception) {
            null
        }
    }
}
