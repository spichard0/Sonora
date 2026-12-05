package com.saulpichardo.sonora

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import com.saulpichardo.sonora.data.FAV_ID
import com.saulpichardo.sonora.data.LibraryRepository
import com.saulpichardo.sonora.data.LibraryState
import com.saulpichardo.sonora.data.Playlist
import com.saulpichardo.sonora.data.Stats
import com.saulpichardo.sonora.data.isEpisodeId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Reproduce en segundo plano, aplica los efectos de sonido, cuenta reproducciones,
 * actualiza el widget y expone la biblioteca a Android Auto.
 */
class PlaybackService : MediaLibraryService() {

    private var session: MediaLibrarySession? = null
    private lateinit var player: ExoPlayer
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var equalizer: Equalizer? = null
    private var dynamics: Any? = null      // DynamicsProcessing (API 28+)
    private var pendingCount = false

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        Engine.init(this)
        Stats.init(this)

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        Engine.player = player

        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (mediaItem == null) return
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && Engine.sleepEndOfTrack.value) {
                    Engine.sleepEndOfTrack.value = false
                    player.pause()
                }
                // Se cuenta más tarde, cuando de verdad se haya escuchado (ver countIfListened)
                pendingCount = true
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED && Engine.sleepEndOfTrack.value) {
                    Engine.sleepEndOfTrack.value = false
                }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                attachEffects(audioSessionId)
            }

            override fun onEvents(player: Player, events: Player.Events) {
                SonoraWidget.push(this@PlaybackService)
            }
        })

        attachEffects(player.audioSessionId)
        scope.launch { Engine.eqEnabled.collect { applyEq() } }
        scope.launch { Engine.eqLevels.collect { applyEq() } }
        scope.launch { Engine.normalize.collect { applyNormalize() } }
        scope.launch { fadeAndTimerLoop() }

        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .setSessionActivity(openApp)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        bg.shutdown()
        Engine.player = null
        try { equalizer?.release() } catch (_: Throwable) {}
        if (Build.VERSION.SDK_INT >= 28) releaseDynamics()
        session?.release()
        player.release()
        session = null
        SonoraWidget.push(this)
        super.onDestroy()
    }

    private fun countPlay() {
        pendingCount = false
        // Los episodios de podcast no cuentan en las estadísticas de música
        player.currentMediaItem?.mediaId?.takeIf { !isEpisodeId(it) }?.let { Stats.record(it) }
    }

    /** Cuenta la reproducción a los 30 s, o a la mitad si la canción dura menos de un minuto. */
    private fun countIfListened() {
        if (!pendingCount || !player.isPlaying) return
        val dur = player.duration
        val need = if (dur > 0 && dur != C.TIME_UNSET) minOf(30_000L, dur / 2) else 30_000L
        if (player.currentPosition >= need) countPlay()
    }

    // ---------- Efectos ----------

    private fun attachEffects(sessionId: Int) {
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId == 0) return
        try { equalizer?.release() } catch (_: Throwable) {}
        equalizer = try {
            Equalizer(0, sessionId).also { eq ->
                val n = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                Engine.eqInfo.value = Engine.EqInfo(
                    freqsHz = (0 until n).map { eq.getCenterFreq(it.toShort()) / 1000 },
                    minMb = range[0].toInt(),
                    maxMb = range[1].toInt(),
                )
            }
        } catch (_: Throwable) {
            null
        }
        applyEq()
        if (Build.VERSION.SDK_INT >= 28) {
            releaseDynamics()
            dynamics = buildDynamics(sessionId)
            applyNormalize()
        }
    }

    private fun applyEq() {
        val eq = equalizer ?: return
        try {
            val levels = Engine.eqLevels.value
            for (i in 0 until eq.numberOfBands.toInt()) {
                eq.setBandLevel(i.toShort(), (levels.getOrNull(i) ?: 0).toShort())
            }
            eq.enabled = Engine.eqEnabled.value
        } catch (_: Throwable) {
        }
    }

    @RequiresApi(28)
    private fun buildDynamics(sessionId: Int): DynamicsProcessing? = try {
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            2, false, 0, false, 0, false, 0, true,
        ).build()
        DynamicsProcessing(0, sessionId, config).apply {
            setInputGainAllChannelsTo(5f)
            setLimiterAllChannelsTo(DynamicsProcessing.Limiter(true, true, 0, 1f, 80f, 10f, -4f, 0f))
            enabled = false
        }
    } catch (_: Throwable) {
        null
    }

    @RequiresApi(28)
    private fun releaseDynamics() {
        try { (dynamics as? DynamicsProcessing)?.release() } catch (_: Throwable) {}
        dynamics = null
    }

    private fun applyNormalize() {
        if (Build.VERSION.SDK_INT >= 28) {
            try { (dynamics as? DynamicsProcessing)?.enabled = Engine.normalize.value } catch (_: Throwable) {}
        }
    }

    /** Fundido al final/inicio de cada canción y temporizador para dormir. */
    private suspend fun fadeAndTimerLoop() {
        while (scope.isActive) {
            countIfListened()
            val sleepAt = Engine.sleepAt.value
            if (sleepAt != null && System.currentTimeMillis() >= sleepAt) {
                Engine.sleepAt.value = null
                player.pause()
            }
            val cf = Engine.crossfadeSec.value * 1000L
            if (cf > 0 && player.isPlaying) {
                val dur = player.duration
                val pos = player.currentPosition
                var v = 1f
                if (dur > 0 && dur != C.TIME_UNSET && dur - pos < cf && (player.hasNextMediaItem() || player.repeatMode != Player.REPEAT_MODE_OFF)) {
                    v = (dur - pos).toFloat() / cf
                }
                if (pos < cf) v = minOf(v, pos.toFloat() / cf)
                player.volume = v.coerceIn(0.05f, 1f)
            } else if (player.volume != 1f) {
                player.volume = 1f
            }
            delay(100)
        }
    }

    // ---------- Android Auto ----------

    // Leer la biblioteca del disco puede tardar: se hace en un hilo aparte, nunca en el principal.
    // Todo lo de abajo (cachedLib, cachedPlaylists) solo se toca desde este hilo.
    private val bg = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

    private var cachedLib: LibraryState? = null
    private var cachedPlaylists: List<Playlist> = emptyList()
    private var cachedAt = 0L

    private fun library(): LibraryState {
        val now = System.currentTimeMillis()
        val lib = cachedLib
        if (lib != null && now - cachedAt < 30_000) return lib
        val repo = LibraryRepository(this)
        val fresh = LibraryState(repo.applyOverrides(repo.load().tracks), loaded = true)
        cachedLib = fresh
        cachedPlaylists = repo.loadPlaylists()
        cachedAt = now
        return fresh
    }

    private fun folderItem(id: String, title: String, subtitle: String? = null, art: String? = null): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setArtworkUri(art?.let { Uri.fromFile(java.io.File(it)) })
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .build()
            )
            .build()

    private fun childrenOf(parentId: String): List<MediaItem> {
        val lib = library()
        return when {
            parentId == ROOT -> listOf(
                folderItem("fav", "Tus me gusta"),
                folderItem("playlists", "Playlists"),
                folderItem("albums", "Álbumes"),
                folderItem("artists", "Artistas"),
                folderItem("songs", "Canciones"),
            )
            parentId == "fav" -> {
                val fav = cachedPlaylists.firstOrNull { it.id == FAV_ID }
                fav?.trackIds?.mapNotNull { lib.byId[it]?.toMediaItem() } ?: emptyList()
            }
            parentId == "playlists" -> cachedPlaylists.filter { it.id != FAV_ID }.map { folderItem("pl:" + it.id, it.name) }
            parentId == "albums" -> lib.albums.take(500).map { folderItem("al:" + it.key, it.title, it.artist, it.cover) }
            parentId == "artists" -> lib.artists.take(500).map { folderItem("ar:" + it.key, it.name, null, it.cover) }
            parentId == "songs" -> lib.songs.take(1000).map { it.toMediaItem() }
            parentId.startsWith("pl:") -> {
                val pl = cachedPlaylists.firstOrNull { it.id == parentId.removePrefix("pl:") }
                pl?.trackIds?.mapNotNull { lib.byId[it]?.toMediaItem() } ?: emptyList()
            }
            parentId.startsWith("al:") -> lib.albumMap[parentId.removePrefix("al:")]?.tracks?.map { it.toMediaItem() } ?: emptyList()
            parentId.startsWith("ar:") -> lib.artistMap[parentId.removePrefix("ar:")]?.tracks?.map { it.toMediaItem() } ?: emptyList()
            else -> emptyList()
        }
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(folderItem(ROOT, "Sonora"), params))

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = bg.submit(Callable {
            val all = childrenOf(parentId)
            val from = (page * pageSize).coerceAtMost(all.size)
            val to = (from + pageSize).coerceAtMost(all.size)
            LibraryResult.ofItemList(all.subList(from, to), params)
        })

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = bg.submit(Callable {
            val item = library().byId[mediaId]?.toMediaItem() ?: folderItem(mediaId, "Sonora")
            LibraryResult.ofItem(item, null)
        })

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            val ownApp = controller.packageName == packageName
            // Las canciones que manda la propia app ya traen su archivo: no hace falta leer el disco
            if (ownApp && mediaItems.all { it.localConfiguration != null }) {
                return Futures.immediateFuture(mediaItems)
            }
            return bg.submit(Callable {
                var lib = library()
                if (mediaItems.any { it.localConfiguration == null && !isEpisodeId(it.mediaId) && !lib.byId.containsKey(it.mediaId) }) {
                    cachedAt = 0L  // quizá es una canción recién añadida: vuelve a leer la biblioteca
                    lib = library()
                }
                // Otras apps (Android Auto, asistentes…) solo pueden pedir canciones de tu biblioteca,
                // nunca un archivo o enlace cualquiera.
                mediaItems.mapNotNull { item ->
                    if (ownApp && item.localConfiguration != null) {
                        item
                    } else if (ownApp && isEpisodeId(item.mediaId)) {
                        // Episodio de podcast pedido por la propia app: su enlace viaja en requestMetadata
                        val u = item.requestMetadata.mediaUri
                        val scheme = u?.scheme ?: ""
                        if (u != null && scheme in setOf("http", "https", "file")) item.buildUpon().setUri(u).build() else null
                    } else {
                        lib.byId[item.mediaId]?.toMediaItem()
                    }
                }.toMutableList()
            })
        }
    }

    companion object {
        private const val ROOT = "root"
    }
}
