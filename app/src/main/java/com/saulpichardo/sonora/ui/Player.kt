package com.saulpichardo.sonora.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.saulpichardo.sonora.Engine
import com.saulpichardo.sonora.MainViewModel
import com.saulpichardo.sonora.PlayerState
import com.saulpichardo.sonora.Screen
import com.saulpichardo.sonora.data.LibraryState
import com.saulpichardo.sonora.data.LyricLine
import com.saulpichardo.sonora.data.Track
import com.saulpichardo.sonora.data.isEpisodeId

// ---------- Mini reproductor (encima de las pestañas) ----------

@Composable
fun MiniPlayer(
    track: Track,
    ps: PlayerState,
    position: Long,
    isFav: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onFav: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
) {
    val dark = isDarkTheme()
    val bg = toneFor(rememberCoverColor(track.cover, track.album), dark)
    val dur = if (ps.durationMs > 0) ps.durationMs else track.durationMs
    val frac = if (dur > 0) (position.toFloat() / dur).coerceIn(0f, 1f) else 0f
    var dragX by remember { mutableFloatStateOf(0f) }

    Column(
        Modifier
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .pointerInput(track.id) {
                // Desliza a la izquierda = siguiente, a la derecha = anterior
                detectHorizontalDragGestures(
                    onDragEnd = {
                        when {
                            dragX < -120f -> onNext()
                            dragX > 120f -> onPrev()
                        }
                        dragX = 0f
                    },
                    onDragCancel = { dragX = 0f },
                ) { change, amount ->
                    change.consume()
                    dragX += amount
                }
            }
            .clickable(onClick = onOpen),
    ) {
        Row(
            Modifier
                .graphicsLayer { translationX = dragX * 0.4f }
                .padding(start = 7.dp, end = 2.dp, top = 7.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverArt(track.cover, track.album, Modifier.size(42.dp), 6.dp, 16.sp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(track.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                Text(track.artist, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
            }
            if (!isEpisodeId(track.id)) {
                IconButton(onClick = onFav) {
                    Icon(
                        if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        "Me gusta",
                        tint = if (isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            IconButton(onClick = onToggle) {
                Icon(if (ps.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Reproducir o pausar", Modifier.size(30.dp))
            }
        }
        Box(
            Modifier
                .padding(horizontal = 10.dp)
                .fillMaxWidth()
                .height(2.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)),
        ) {
            Box(Modifier.fillMaxWidth(frac).height(2.dp).background(MaterialTheme.colorScheme.onSurface))
        }
        Spacer(Modifier.height(2.dp))
    }
}

// ---------- Pantalla de reproducción ----------

@Composable
fun NowPlaying(
    vm: MainViewModel,
    lib: LibraryState,
    track: Track,
    ps: PlayerState,
    position: Long,
    isFav: Boolean,
    ui: UiHost,
    onClose: () -> Unit,
) {
    val dark = isDarkTheme()
    val top = toneFor(rememberCoverColor(track.cover, track.album), dark, if (dark) 0.30f else 0.80f)
    val bgColor = MaterialTheme.colorScheme.background
    val dur = if (ps.durationMs > 0) ps.durationMs else track.durationMs
    var dragging by remember { mutableStateOf<Float?>(null) }
    val frac = if (dur > 0) (position.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val shown = dragging ?: frac
    val onBg = MaterialTheme.colorScheme.onBackground
    var dragY by remember { mutableFloatStateOf(0f) }
    var showLyrics by remember { mutableStateOf(false) }
    val sleepAt by Engine.sleepAt.collectAsState()
    val sleepEnd by Engine.sleepEndOfTrack.collectAsState()
    val eqOn by Engine.eqEnabled.collectAsState()
    val isEpisode = isEpisodeId(track.id)

    // Arrastra hacia abajo la parte de arriba para cerrar
    val closeDrag = Modifier.pointerInput(Unit) {
        detectVerticalDragGestures(
            onDragEnd = {
                if (dragY > 260f) onClose()
                dragY = 0f
            },
            onDragCancel = { dragY = 0f },
        ) { change, amount ->
            change.consume()
            dragY = (dragY + amount).coerceAtLeast(0f)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = dragY }
            .background(bgColor)
            .background(Brush.verticalGradient(0f to top, 0.7f to bgColor))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                Row(closeDrag.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Cerrar", Modifier.size(30.dp)) }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("REPRODUCIENDO DESDE", fontSize = 10.sp, letterSpacing = 1.4.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            ps.context.ifEmpty { track.album },
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (isEpisode) {
                        Spacer(Modifier.width(48.dp))
                    } else {
                        IconButton(onClick = { songMenu(vm, ui, track) }) { Icon(Icons.Rounded.MoreVert, "Más opciones") }
                    }
                }
            }
            item {
                Box(
                    closeDrag
                        .padding(vertical = 24.dp)
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .aspectRatio(1f),
                ) {
                    if (showLyrics) {
                        LyricsPanel(vm, track, position, Modifier.fillMaxSize())
                    } else {
                        CoverArt(track.cover, track.album, Modifier.fillMaxSize(), corner = 14.dp, fontSize = 96.sp)
                    }
                }
            }
            item {
                Row(Modifier.widthIn(max = 520.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(track.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            track.artist,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable {
                                vm.nowPlaying = false
                                if (isEpisode) vm.navigate(Screen.PodcastDetail(track.root))
                                else vm.navigate(Screen.ArtistDetail(track.artists.first().lowercase()))
                            },
                        )
                    }
                    if (!isEpisode) {
                        IconButton(onClick = { vm.toggleFav(track.id) }) {
                            Icon(
                                if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                "Me gusta",
                                tint = if (isFav) MaterialTheme.colorScheme.primary else onBg,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }
            }
            item {
                Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(top = 12.dp)) {
                    Slider(
                        value = shown,
                        onValueChange = { dragging = it },
                        onValueChangeFinished = {
                            dragging?.let { vm.seekTo((it * dur).toLong()) }
                            dragging = null
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = onBg,
                            activeTrackColor = onBg,
                            inactiveTrackColor = onBg.copy(alpha = 0.22f),
                        ),
                    )
                    Row(Modifier.fillMaxWidth()) {
                        Text(fmtTime((shown * dur).toLong()), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.weight(1f))
                        Text(fmtTime(dur), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                Row(
                    Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (isEpisode) {
                        IconButton(onClick = { vm.seekBy(-10_000L) }) {
                            Icon(Icons.Rounded.Replay10, "Atrasar 10 segundos", Modifier.size(30.dp))
                        }
                    } else {
                        IconButton(onClick = { vm.toggleShuffle() }) {
                            Icon(Icons.Rounded.Shuffle, "Aleatorio", tint = if (ps.shuffle) MaterialTheme.colorScheme.primary else onBg.copy(alpha = 0.7f))
                        }
                    }
                    IconButton(onClick = { vm.previous() }, modifier = Modifier.size(56.dp)) {
                        Icon(Icons.Rounded.SkipPrevious, "Anterior", Modifier.size(38.dp))
                    }
                    Box(
                        Modifier.size(72.dp).clip(CircleShape).background(onBg).clickable { vm.togglePlay() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(if (ps.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Reproducir o pausar", tint = bgColor, modifier = Modifier.size(40.dp))
                    }
                    IconButton(onClick = { vm.next() }, modifier = Modifier.size(56.dp)) {
                        Icon(Icons.Rounded.SkipNext, "Siguiente", Modifier.size(38.dp))
                    }
                    if (isEpisode) {
                        IconButton(onClick = { vm.seekBy(30_000L) }) {
                            Icon(Icons.Rounded.Forward30, "Adelantar 30 segundos", Modifier.size(30.dp))
                        }
                    } else {
                        IconButton(onClick = { vm.cycleRepeat() }) {
                            Icon(
                                if (ps.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                "Repetir",
                                tint = if (ps.repeat != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary else onBg.copy(alpha = 0.7f),
                            )
                        }
                    }
                }
            }
            // Atajos: letra, temporizador, velocidad y ecualizador
            item {
                Row(
                    Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    if (!isEpisode) {
                        QuickAction(Icons.Rounded.Lyrics, "Letra", showLyrics) { showLyrics = !showLyrics }
                    }
                    QuickAction(Icons.Rounded.Bedtime, "Dormir", sleepAt != null || sleepEnd) { sleepMenu(vm, ui) }
                    QuickAction(Icons.Rounded.Speed, formatSpeed(vm.speed), vm.speed != 1f) { speedMenu(vm, ui) }
                    QuickAction(Icons.Rounded.Equalizer, "Ecualizador", eqOn) {
                        vm.nowPlaying = false
                        vm.navigate(Screen.Equalizer)
                    }
                }
            }
            item {
                Text(
                    "A continuación",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(top = 8.dp, bottom = 6.dp),
                )
            }
            if (ps.upNext.isEmpty()) {
                item {
                    Text(
                        if (ps.repeat == Player.REPEAT_MODE_ALL) "La cola vuelve a empezar al terminar." else "No hay más canciones en la cola.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
                    )
                }
            }
            items(ps.upNext, key = { "q_${it.first}" }) { (index, id) ->
                val t = lib.byId[id] ?: vm.trackFor(id)
                if (t != null) {
                    Row(
                        Modifier
                            .widthIn(max = 520.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { vm.jumpTo(index) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CoverArt(t.cover, t.album, Modifier.size(44.dp), 6.dp, 15.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                            Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    val color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, tint = color)
        Text(label, fontSize = 11.sp, color = color, maxLines = 1)
    }
}

// ---------- Letra sincronizada (.lrc) ----------

@Composable
private fun LyricsPanel(vm: MainViewModel, track: Track, position: Long, modifier: Modifier) {
    val lines by produceState<List<LyricLine>?>(null, track.id, track.lyrics) { value = vm.loadLyrics(track) }
    val listState = rememberLazyListState()
    val l = lines
    val timed = l != null && l.isNotEmpty() && l.first().timeMs >= 0
    val current = if (timed && l != null) l.indexOfLast { it.timeMs <= position + 300 } else -1

    LaunchedEffect(current) {
        if (current >= 0) listState.animateScrollToItem((current - 2).coerceAtLeast(0))
    }

    Box(
        modifier.clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = if (isDarkTheme()) 0.35f else 0.08f)),
    ) {
        if (l.isNullOrEmpty()) {
            Text(
                "Esta canción no tiene letra.\n\nPara verla, pon un archivo .lrc con el mismo nombre que la canción en su carpeta (por ejemplo \"Mi canción.mp3\" y \"Mi canción.lrc\") y toca Actualizar biblioteca.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            )
        } else {
            LazyColumn(state = listState, contentPadding = PaddingValues(vertical = 24.dp, horizontal = 20.dp)) {
                itemsIndexed(l) { i, line ->
                    val active = i == current
                    Text(
                        line.text.ifEmpty { "♪" },
                        fontSize = if (active) 22.sp else 19.sp,
                        lineHeight = 26.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (!timed || active) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = timed) { vm.seekTo(line.timeMs) }
                            .padding(vertical = 6.dp),
                    )
                }
            }
        }
    }
}
