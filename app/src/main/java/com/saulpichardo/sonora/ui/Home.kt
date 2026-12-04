package com.saulpichardo.sonora.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saulpichardo.sonora.MainViewModel
import com.saulpichardo.sonora.PlayerState
import com.saulpichardo.sonora.Screen
import com.saulpichardo.sonora.data.FAV_ID
import com.saulpichardo.sonora.data.LibraryState
import com.saulpichardo.sonora.data.Playlist
import com.saulpichardo.sonora.data.Stats
import com.saulpichardo.sonora.data.Track
import java.util.Calendar

private fun greeting(): String {
    val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when {
        h < 12 -> "Buenos días"
        h < 19 -> "Buenas tardes"
        else -> "Buenas noches"
    }
}

private fun topArtistKey(lib: LibraryState, stats: Stats.Data): String? {
    val counts = HashMap<String, Int>()
    stats.counts.forEach { (id, n) -> lib.byId[id]?.artists?.forEach { a -> counts[a.lowercase()] = (counts[a.lowercase()] ?: 0) + n } }
    return counts.maxByOrNull { it.value }?.key ?: lib.artists.maxByOrNull { it.tracks.size }?.key
}

/** Listas automáticas: título y canciones. */
fun smartList(kind: String, lib: LibraryState, stats: Stats.Data, seed: Long): Pair<String, List<Track>> {
    return when {
        kind == "recent" -> "Escuchadas recientemente" to
            stats.history.asReversed().map { it.second }.distinct().mapNotNull { lib.byId[it] }.take(100)
        kind == "most" -> "Más escuchadas" to
            lib.tracks.filter { (stats.counts[it.id] ?: 0) > 0 }.sortedByDescending { stats.counts[it.id] ?: 0 }.take(100)
        kind == "added" -> "Recién añadidas" to lib.tracks.sortedByDescending { it.modified }.take(100)
        kind == "unplayed" -> "Sin escuchar" to lib.tracks.filter { (stats.counts[it.id] ?: 0) == 0 }.shuffled(kotlin.random.Random(seed))
        kind == "month" -> {
            val since = System.currentTimeMillis() - 30L * 24 * 3600 * 1000
            val c = HashMap<String, Int>()
            stats.history.forEach { (t, id) -> if (t >= since) c[id] = (c[id] ?: 0) + 1 }
            "Favoritas del mes" to c.entries.sortedByDescending { it.value }.mapNotNull { lib.byId[it.key] }.take(50)
        }
        kind == "mix" -> "Mix aleatorio" to lib.tracks.shuffled(kotlin.random.Random(seed)).take(50)
        kind.startsWith("artist:") -> {
            val a = lib.artistMap[kind.removePrefix("artist:")]
            ("Mix de " + (a?.name ?: "artista")) to (a?.tracks ?: emptyList()).shuffled(kotlin.random.Random(seed))
        }
        else -> "Lista" to emptyList()
    }
}

private fun smartIcon(kind: String): ImageVector = when {
    kind == "recent" -> Icons.Rounded.History
    kind == "most" -> Icons.Rounded.TrendingUp
    kind == "added" -> Icons.Rounded.NewReleases
    kind == "unplayed" -> Icons.Rounded.AutoAwesome
    kind == "month" -> Icons.Rounded.Whatshot
    kind.startsWith("artist:") -> Icons.Rounded.Person
    else -> Icons.Rounded.Casino
}

// ---------- Inicio ----------

@Composable
fun HomeScreen(
    vm: MainViewModel,
    lib: LibraryState,
    playlists: List<Playlist>,
    ps: PlayerState,
    onPickFolder: () -> Unit,
) {
    if (!lib.loaded) return
    if (lib.tracks.isEmpty()) {
        EmptyLibrary(onPickFolder)
        return
    }
    val stats by vm.stats.collectAsState()
    val seed = remember { System.currentTimeMillis() / (3600 * 1000) }
    val recent = remember(stats, lib) { smartList("recent", lib, stats, seed).second.take(15) }
    val most = remember(stats, lib) { smartList("most", lib, stats, seed).second.take(15) }
    val added = remember(lib) { smartList("added", lib, stats, seed).second.take(15) }
    val topArtist = remember(stats, lib) { topArtistKey(lib, stats) }

    // Accesos rápidos: Tus me gusta + playlists + álbumes recientes
    val quick = remember(playlists, lib, stats) {
        val out = ArrayList<Triple<String, String, () -> Unit>>()
        val fav = playlists.firstOrNull { it.id == FAV_ID }
        if (fav != null) out.add(Triple("pl:" + fav.id, fav.name, { vm.navigate(Screen.PlaylistDetail(fav.id)) }))
        sortedPlaylists(playlists).filter { it.id != FAV_ID }.take(3).forEach { p ->
            out.add(Triple("pl:" + p.id, p.name, { vm.navigate(Screen.PlaylistDetail(p.id)) }))
        }
        recent.map { it.albumKey }.distinct().mapNotNull { lib.albumMap[it] }.forEach { a ->
            if (out.size < 6) out.add(Triple("al:" + a.key, a.title, { vm.navigate(Screen.AlbumDetail(a.key)) }))
        }
        lib.albums.forEach { a -> if (out.size < 6 && out.none { it.first == "al:" + a.key }) out.add(Triple("al:" + a.key, a.title, { vm.navigate(Screen.AlbumDetail(a.key)) })) }
        out.take(6)
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Text(
                greeting(),
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
            )
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                quick.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (key, title, open) ->
                            Row(
                                Modifier
                                    .weight(1f)
                                    .height(56.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable(onClick = open),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (key.startsWith("pl:")) {
                                    val p = playlists.firstOrNull { "pl:" + it.id == key }
                                    if (p != null) PlaylistArt(p, lib, Modifier.size(56.dp), 0.dp, 22.dp)
                                } else {
                                    val a = lib.albumMap[key.removePrefix("al:")]
                                    CoverArt(a?.cover, title, Modifier.size(56.dp), 0.dp, 20.sp)
                                }
                                Text(
                                    title,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                )
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        if (recent.isNotEmpty()) {
            item { SectionTitle("Escuchadas recientemente", "Ver todo") { vm.navigate(Screen.Smart("recent")) } }
            item { TrackShelf(vm, recent, ps, "Escuchadas recientemente") }
        }
        item { SectionTitle("Hecho para ti") }
        item {
            val mixes = buildList {
                add("mix")
                if (topArtist != null) add("artist:$topArtist")
                add("unplayed")
                if (stats.history.isNotEmpty()) add("month")
                add("added")
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(mixes) { kind ->
                    val title = smartList(kind, lib, stats, seed).first
                    MixCard(title, kind) { vm.navigate(Screen.Smart(kind)) }
                }
            }
        }
        if (most.isNotEmpty()) {
            item { SectionTitle("Más escuchadas", "Ver todo") { vm.navigate(Screen.Smart("most")) } }
            item { TrackShelf(vm, most, ps, "Más escuchadas") }
        }
        item { SectionTitle("Recién añadidas", "Ver todo") { vm.navigate(Screen.Smart("added")) } }
        item { TrackShelf(vm, added, ps, "Recién añadidas") }
        item {
            val year = Calendar.getInstance().get(Calendar.YEAR)
            Box(
                Modifier
                    .padding(16.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF5B3DF5), Color(0xFFE2497B), Color(0xFFFFB347))))
                    .clickable { vm.navigate(Screen.Wrapped) }
                    .padding(20.dp),
            ) {
                Column {
                    Text("Tu $year en Sonora", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Tus canciones y artistas más escuchados del año",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 14.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackShelf(vm: MainViewModel, list: List<Track>, ps: PlayerState, ctxName: String) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        itemsIndexed(list, key = { _, t -> t.id }) { i, t ->
            Column(
                Modifier
                    .width(132.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { vm.playTracks(list, i, null, ctxName) },
            ) {
                CoverArt(t.cover, t.album, Modifier.size(132.dp), 10.dp, 40.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    t.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = if (ps.currentId == t.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                )
                Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun MixCard(title: String, kind: String, onClick: () -> Unit) {
    val h = hueOf(kind + title)
    Box(
        Modifier
            .size(140.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.linearGradient(listOf(Color.hsv(h, 0.55f, 0.55f), Color.hsv((h + 60f) % 360f, 0.6f, 0.25f))))
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        Icon(smartIcon(kind), null, tint = Color.White, modifier = Modifier.size(28.dp))
        Text(
            title,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            lineHeight = 19.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}

// ---------- Listas automáticas ----------

@Composable
fun SmartScreen(vm: MainViewModel, lib: LibraryState, kind: String, ps: PlayerState, ui: UiHost) {
    val stats by vm.stats.collectAsState()
    val seed = remember(kind) { System.currentTimeMillis() }
    val (title, list) = remember(kind, lib, seed) { smartList(kind, lib, stats, seed) }
    val duration = list.sumOf { it.durationMs }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            DetailHeader(
                seed = kind + title,
                eyebrow = "Lista automática",
                title = title,
                subtitle = songsLabel(list.size) + if (duration > 0) " · " + fmtLong(duration) else "",
                onBack = { vm.back() },
                onMore = null,
                onPlay = if (list.isEmpty()) null else ({ vm.playTracks(list, 0, null, title) }),
                onShuffle = if (list.isEmpty()) null else ({ vm.playTracks(list, -1, true, title) }),
            ) { m ->
                val h = hueOf(kind + title)
                Box(
                    m.clip(RoundedCornerShape(12.dp))
                        .background(Brush.linearGradient(listOf(Color.hsv(h, 0.55f, 0.55f), Color.hsv((h + 60f) % 360f, 0.6f, 0.25f)))),
                    contentAlignment = Alignment.Center,
                ) { Icon(smartIcon(kind), null, tint = Color.White, modifier = Modifier.size(72.dp)) }
            }
        }
        if (list.isEmpty()) {
            item {
                Text(
                    "Todavía no hay canciones aquí. Escucha un poco de música y vuelve más tarde.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
        itemsIndexed(list, key = { _, t -> t.id }) { i, t ->
            val plays = stats.counts[t.id] ?: 0
            SongRow(
                track = t,
                playing = ps.currentId == t.id,
                subtitle = t.artist + if (kind == "most" || kind == "month") " · $plays reproducciones" else "",
                onClick = { vm.playTracks(list, i, null, title) },
                onMore = { songMenu(vm, ui, t) },
            ) { CoverArt(t.cover, t.album, Modifier.size(46.dp), 6.dp, 16.sp) }
        }
    }
}

// ---------- Tu año en Sonora ----------

@Composable
fun WrappedScreen(vm: MainViewModel, lib: LibraryState) {
    val stats by vm.stats.collectAsState()
    val cal = Calendar.getInstance()
    val year = cal.get(Calendar.YEAR)
    cal.set(year, Calendar.JANUARY, 1, 0, 0, 0)
    val start = cal.timeInMillis

    val plays = remember(stats) { stats.history.filter { it.first >= start } }
    val minutes = remember(plays, lib) { plays.sumOf { lib.byId[it.second]?.durationMs ?: 0L } / 60000 }
    val topSongs = remember(plays, lib) {
        plays.groupingBy { it.second }.eachCount().entries.sortedByDescending { it.value }
            .mapNotNull { e -> lib.byId[e.key]?.let { it to e.value } }.take(5)
    }
    val topArtists = remember(plays, lib) {
        val c = HashMap<String, Int>()
        plays.forEach { (_, id) -> lib.byId[id]?.artists?.forEach { a -> c[a] = (c[a] ?: 0) + 1 } }
        c.entries.sortedByDescending { it.value }.take(5).map { it.key to it.value }
    }
    val days = remember(plays) {
        plays.map { val c = Calendar.getInstance(); c.timeInMillis = it.first; c.get(Calendar.DAY_OF_YEAR) }.distinct().size
    }

    LazyColumn(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2A1B6B), MaterialTheme.colorScheme.background))),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item {
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.IconButton(onClick = { vm.back() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás", tint = Color.White)
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 24.dp)) {
                Text("TU AÑO EN SONORA", color = Color.White.copy(alpha = 0.7f), letterSpacing = 2.sp, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("$year", color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Black)
            }
        }
        if (plays.isEmpty()) {
            item {
                Text(
                    "Aún no hay reproducciones este año. Escucha música en Sonora y aquí verás tu resumen.",
                    color = Color.White,
                    modifier = Modifier.padding(24.dp),
                )
            }
            return@LazyColumn
        }
        item {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("$minutes", "minutos escuchados", Modifier.weight(1f))
                StatCard("${plays.size}", "reproducciones", Modifier.weight(1f))
                StatCard("$days", "días con música", Modifier.weight(1f))
            }
        }
        if (topArtists.isNotEmpty()) {
            item { WrappedTitle("Tus artistas favoritos") }
            itemsIndexed(topArtists) { i, (name, n) ->
                val a = lib.artistMap[name.lowercase()]
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { if (a != null) vm.navigate(Screen.ArtistDetail(a.key)) }
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${i + 1}", fontSize = 22.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(34.dp))
                    CoverArt(a?.cover, name, Modifier.size(52.dp), 200.dp, 18.sp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("$n reproducciones", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                }
            }
        }
        if (topSongs.isNotEmpty()) {
            item { WrappedTitle("Tus canciones más escuchadas") }
            itemsIndexed(topSongs) { i, (t, n) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { vm.playTracks(topSongs.map { it.first }, i, null, "Tu $year en Sonora") }
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${i + 1}", fontSize = 22.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(34.dp))
                    CoverArt(t.cover, t.album, Modifier.size(52.dp), 6.dp, 18.sp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${t.artist} · $n veces", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(value: String, label: String, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .padding(14.dp),
    ) {
        Text(value, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black, maxLines = 1)
        Text(label, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, lineHeight = 14.sp)
    }
}

@Composable
private fun WrappedTitle(text: String) {
    Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp))
}
