package com.saulpichardo.sonora.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.toArgb
import android.graphics.BitmapFactory
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.saulpichardo.sonora.data.Album
import com.saulpichardo.sonora.data.FAV_ID
import com.saulpichardo.sonora.data.LibraryState
import com.saulpichardo.sonora.data.Playlist
import com.saulpichardo.sonora.data.Track
import java.io.File
import java.text.Normalizer

// ---------- Utilidades ----------

fun hueOf(seed: String): Float = (((seed.hashCode() % 360) + 360) % 360).toFloat()

fun seedColor(seed: String): Color = Color.hsv(hueOf(seed), 0.45f, 0.55f)

@Composable
fun isDarkTheme(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

fun fmtTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

fun fmtLong(ms: Long): String {
    val min = Math.round(ms / 60000.0)
    return if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min"
}

fun songsLabel(n: Int) = if (n == 1) "1 canción" else "$n canciones"

fun norm(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()

// ---------- Portadas ----------

@Composable
fun CoverArt(
    path: String?,
    seed: String,
    modifier: Modifier = Modifier,
    corner: Dp = 8.dp,
    fontSize: TextUnit = 18.sp,
) {
    val h = hueOf(seed)
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(listOf(Color.hsv(h, 0.45f, 0.45f), Color.hsv((h + 50f) % 360f, 0.5f, 0.18f)))),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            seed.trim().take(1).uppercase().ifEmpty { "♪" },
            color = Color.White.copy(alpha = 0.85f),
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
        )
        if (path != null) {
            AsyncImage(
                // Portadas de podcasts = enlaces web; de canciones = archivos guardados en el teléfono
                model = if (path.startsWith("http://") || path.startsWith("https://")) path else File(path),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
fun PlaylistArt(pl: Playlist, lib: LibraryState, modifier: Modifier, corner: Dp = 8.dp, iconSize: Dp = 26.dp) {
    if (pl.id == FAV_ID) {
        Box(
            modifier
                .clip(RoundedCornerShape(corner))
                .background(Brush.linearGradient(listOf(Color(0xFF5B3DF5), Color(0xFF3DDC97)))),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Favorite, null, tint = Color.White, modifier = Modifier.size(iconSize)) }
        return
    }
    val first = pl.trackIds.firstNotNullOfOrNull { lib.byId[it] }
    if (first != null) {
        CoverArt(first.cover, first.album, modifier, corner, (iconSize.value * 0.8f).sp)
    } else {
        Box(
            modifier.clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.QueueMusic, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(iconSize))
        }
    }
}

// ---------- Filas y tarjetas ----------

@Composable
fun SongRow(
    track: Track,
    playing: Boolean,
    subtitle: String,
    onClick: () -> Unit,
    onMore: (() -> Unit)?,
    leading: @Composable () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Medium,
                color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                subtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (track.durationMs > 0) {
            Text(
                fmtTime(track.durationMs),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        if (onMore != null) {
            IconButton(onClick = onMore) {
                Icon(Icons.Rounded.MoreVert, "Más opciones", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
}

@Composable
fun TrackNumber(n: Int, playing: Boolean) {
    Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) {
        Text(
            "$n",
            color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun AlbumCard(a: Album, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)) {
        CoverArt(a.cover, a.title, Modifier.fillMaxWidth().aspectRatio(1f), 10.dp, 44.sp)
        Spacer(Modifier.height(8.dp))
        Text(a.title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(a.artist, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
fun ListRow(title: String, subtitle: String?, onClick: () -> Unit, art: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        art()
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            }
        }
    }
}

// ---------- Encabezados ----------

@Composable
fun PageHeader(title: String, count: String?, actions: @Composable RowScope.() -> Unit = {}) {
    Column(Modifier.padding(top = 8.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(title, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
            if (count != null) {
                Spacer(Modifier.width(8.dp))
                Text(count, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 5.dp))
            }
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
    }
}

@Composable
fun PillButton(icon: ImageVector, text: String, accent: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (accent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }
    }
}

@Composable
fun DetailHeader(
    seed: String,
    cover: String? = null,
    eyebrow: String,
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    onMore: (() -> Unit)?,
    onPlay: (() -> Unit)?,
    onShuffle: (() -> Unit)?,
    art: @Composable (Modifier) -> Unit,
) {
    val tint = rememberCoverColor(cover, seed)
    Column(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.5f), Color.Transparent)))
            .padding(horizontal = 16.dp),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.padding(top = 4.dp)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás")
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            art(Modifier.size(220.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(
            eyebrow.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            letterSpacing = 1.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(title, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onMore != null) {
                IconButton(onClick = onMore) { Icon(Icons.Rounded.MoreVert, "Más opciones") }
            }
            Spacer(Modifier.weight(1f))
            if (onShuffle != null) {
                IconButton(onClick = onShuffle) { Icon(Icons.Rounded.Shuffle, "Aleatorio") }
                Spacer(Modifier.width(8.dp))
            }
            if (onPlay != null) {
                FilledIconButton(
                    onClick = onPlay,
                    modifier = Modifier.size(56.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) { Icon(Icons.Rounded.PlayArrow, "Reproducir", Modifier.size(30.dp)) }
            }
        }
    }
}

// ---------- Estado vacío ----------

@Composable
fun EmptyLibrary(onPickFolder: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(96.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.LibraryMusic, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(24.dp))
        Text("Tu música, sin internet", fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            "Elige la carpeta donde guardas tu música y la organizo por álbumes automáticamente.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onPickFolder,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            modifier = Modifier.height(50.dp),
        ) {
            Icon(Icons.Rounded.FolderOpen, null)
            Spacer(Modifier.width(8.dp))
            Text("Elegir carpeta de música", fontWeight = FontWeight.SemiBold)
        }
    }
}

// ---------- Colores dinámicos según la carátula ----------

private val coverColorCache = HashMap<String, Int>()

/** Color principal de la carátula (o uno derivado del nombre si no hay carátula). */
@Composable
fun rememberCoverColor(path: String?, seed: String): Color {
    val fallback = seedColor(seed)
    val color by produceState<Color?>(path?.let { coverColorCache[it] }?.let { Color(it) }, path) {
        if (path == null) {
            value = null
            return@produceState
        }
        coverColorCache[path]?.let {
            value = Color(it)
            return@produceState
        }
        val argb = withContext(Dispatchers.Default) {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= 160) sample *= 2
                val bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
                if (bmp == null) 0 else {
                    val p = Palette.from(bmp).generate()
                    p.getVibrantColor(p.getMutedColor(p.getDominantColor(0)))
                }
            } catch (_: Throwable) {
                0
            }
        }
        if (argb != 0) {
            coverColorCache[path] = argb
            value = Color(argb)
        }
    }
    return color ?: fallback
}

/** Ajusta un color para usarlo de fondo en tema oscuro o claro. */
fun toneFor(color: Color, dark: Boolean, lightness: Float? = null): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color.toArgb(), hsl)
    hsl[1] = hsl[1].coerceAtMost(if (dark) 0.55f else 0.5f)
    hsl[2] = lightness ?: if (dark) 0.22f else 0.88f
    return Color(ColorUtils.HSLToColor(hsl))
}
