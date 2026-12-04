package com.saulpichardo.sonora

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import com.saulpichardo.sonora.data.FAV_ID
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
import kotlinx.coroutines.withContext
import kotlin.random.Random

sealed interface Screen {
    data object Albums : Screen
    data object Songs : Screen
    data object Playlists : Screen
    data object Search : Screen
    data object Artists : Screen
    data class ArtistDetail(val key: String) : Screen
    data class AlbumDetail(val key: String) : Screen
    data class PlaylistDetail(val id: String) : Screen
}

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
    val stack = mutableStateListOf<Screen>(Screen.Albums)
    var nowPlaying by mutableStateOf(false)
    var query by mutableStateOf("")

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
        viewModelScope.launch {
            val snap = withContext(Dispatchers.IO) { repo.load() }
            var pls = withContext(Dispatchers.IO) { repo.loadPlaylists() }
            if (pls.none { it.id == FAV_ID }) {
                pls = listOf(Playlist(FAV_ID, "Tus me gusta", emptyList(), System.currentTimeMillis())) + pls
            }
            playlists.value = pls
            folders.value = snap.folders
            library.value = LibraryState(snap.tracks, loaded = true)
            maybeRestore()
            if (snap.folders.isNotEmpty()) rescan(silent = true)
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
                    if (restored && c.isPlaying && ++tick % 10 == 0) {
                        prefs.edit().putLong("pos", c.currentPosition).apply()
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
        val tracks = library.value.tracks.filter { it.root != folder }
        library.value = LibraryState(tracks, loaded = true)
        viewModelScope.launch(Dispatchers.IO) { repo.save(fs, tracks) }
        pruneQueue()
        toast("Carpeta quitada")
    }

    fun rescan(silent: Boolean = false) {
        scanJob?.cancel()
        val fs = folders.value
        if (fs.isEmpty()) return
        scanJob = viewModelScope.launch {
            scan.value = ScanState(0, 0, "")
            val before = library.value.tracks
            try {
                val result = withContext(Dispatchers.IO) {
                    val r = repo.scan(fs, before, { !isActive }) { d, t, n -> scan.value = ScanState(d, t, n) }
                    repo.save(fs, r)
                    r
                }
                library.value = LibraryState(result, loaded = true)
                scan.value = null
                pruneQueue()
                val added = result.size - before.size
                when {
                    !silent -> toast("${result.size} canciones en tu biblioteca")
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

    fun addToPlaylist(playlistId: String, ids: List<String>) {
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
        toast(if (added > 0) "Añadido a $name" else "Ya estaba en $name")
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
                val orig = originalOrder.filter { byId.containsKey(it) }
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
            val beforeItems = before.mapNotNull { byId[it]?.toMediaItem() }
            val afterItems = after.mapNotNull { byId[it]?.toMediaItem() }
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
            if (!byId.containsKey(c.getMediaItemAt(i).mediaId)) c.removeMediaItem(i)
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
        if (c.mediaItemCount > 0) {
            syncPlayer(saveQueue = false)
            return
        }
        c.repeatMode = prefs.getInt("repeat", Player.REPEAT_MODE_OFF)
        val byId = library.value.byId
        val items = prefs.getString("queue", null)?.split('\n')?.mapNotNull { byId[it] } ?: emptyList()
        if (items.isEmpty()) {
            syncPlayer(saveQueue = false)
            return
        }
        val curId = prefs.getString("cur", null)
        val idx = items.indexOfFirst { it.id == curId }.coerceAtLeast(0)
        c.setMediaItems(items.map { it.toMediaItem() }, idx, prefs.getLong("pos", 0L))
        c.prepare()
    }
}
