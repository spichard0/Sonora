package com.saulpichardo.sonora.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.saulpichardo.sonora.MainViewModel
import com.saulpichardo.sonora.PlayerState
import com.saulpichardo.sonora.Screen
import com.saulpichardo.sonora.data.LibraryState
import com.saulpichardo.sonora.data.Track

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
) {
    val h = hueOf(track.album)
    val bg = if (isDarkTheme()) Color.hsv(h, 0.30f, 0.20f) else Color.hsv(h, 0.22f, 0.93f)
    val dur = if (ps.durationMs > 0) ps.durationMs else track.durationMs
    val frac = if (dur > 0) (position.toFloat() / dur).coerceIn(0f, 1f) else 0f

    Column(
        Modifier
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable(onClick = onOpen),
    ) {
        Row(Modifier.padding(start = 7.dp, end = 2.dp, top = 7.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverArt(track.cover, track.album, Modifier.size(42.dp), 6.dp, 16.sp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(track.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                Text(track.artist, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
            }
            IconButton(onClick = onFav) {
                Icon(
                    if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    "Me gusta",
                    tint = if (isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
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
    val h = hueOf(track.album)
    val top = if (dark) Color.hsv(h, 0.45f, 0.32f) else Color.hsv(h, 0.30f, 0.86f)
    val bgColor = MaterialTheme.colorScheme.background
    val dur = if (ps.durationMs > 0) ps.durationMs else track.durationMs
    var dragging by remember { mutableStateOf<Float?>(null) }
    val frac = if (dur > 0) (position.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val shown = dragging ?: frac
    val onBg = MaterialTheme.colorScheme.onBackground

    Box(
        Modifier
            .fillMaxSize()
            .background(bgColor)
            .background(Brush.verticalGradient(0f to top, 0.65f to bgColor))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Cerrar", Modifier.size(30.dp)) }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "REPRODUCIENDO DESDE",
                            fontSize = 10.sp,
                            letterSpacing = 1.4.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            ps.context.ifEmpty { track.album },
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                    IconButton(onClick = { songMenu(vm, ui, track) }) { Icon(Icons.Rounded.MoreVert, "Más opciones") }
                }
            }
            item {
                CoverArt(
                    track.cover,
                    track.album,
                    Modifier
                        .padding(vertical = 28.dp)
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .aspectRatio(1f),
                    corner = 14.dp,
                    fontSize = 96.sp,
                )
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
                                vm.navigate(Screen.ArtistDetail(track.artists.first().lowercase()))
                            },
                        )
                    }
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
                    Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(onClick = { vm.toggleShuffle() }) {
                        Icon(
                            Icons.Rounded.Shuffle,
                            "Aleatorio",
                            tint = if (ps.shuffle) MaterialTheme.colorScheme.primary else onBg.copy(alpha = 0.7f),
                        )
                    }
                    IconButton(onClick = { vm.previous() }, modifier = Modifier.size(56.dp)) {
                        Icon(Icons.Rounded.SkipPrevious, "Anterior", Modifier.size(38.dp))
                    }
                    Box(
                        Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(onBg)
                            .clickable { vm.togglePlay() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (ps.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            "Reproducir o pausar",
                            tint = bgColor,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                    IconButton(onClick = { vm.next() }, modifier = Modifier.size(56.dp)) {
                        Icon(Icons.Rounded.SkipNext, "Siguiente", Modifier.size(38.dp))
                    }
                    IconButton(onClick = { vm.cycleRepeat() }) {
                        Icon(
                            if (ps.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            "Repetir",
                            tint = if (ps.repeat != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary else onBg.copy(alpha = 0.7f),
                        )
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
                val t = lib.byId[id]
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
                            Text(
                                t.artist,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
