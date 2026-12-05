package com.saulpichardo.sonora.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saulpichardo.sonora.DlState
import com.saulpichardo.sonora.LibSection
import com.saulpichardo.sonora.MainViewModel
import com.saulpichardo.sonora.PlayerState
import com.saulpichardo.sonora.Screen
import com.saulpichardo.sonora.data.Album
import com.saulpichardo.sonora.data.FAV_ID
import com.saulpichardo.sonora.data.LibraryState
import com.saulpichardo.sonora.data.Playlist
import com.saulpichardo.sonora.data.Track

@Composable
fun SectionTitle(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 18.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

// ---------- Orden ----------

val ALBUM_SORTS = listOf("A-Z", "Artista", "Año", "Recientes")
val SONG_SORTS = listOf("A-Z", "Artista", "Recientes", "Duración", "Más escuchadas")

fun sortAlbums(list: List<Album>, mode: String): List<Album> = when (mode) {
    "Artista" -> list.sortedWith { a, b -> com.saulpichardo.sonora.data.collator.compare(a.artist, b.artist) }
    "Año" -> list.sortedByDescending { it.year }
    "Recientes" -> list.sortedByDescending { al -> al.tracks.maxOf { it.modified } }
    else -> list
}

fun sortSongs(list: List<Track>, mode: String, counts: Map<String, Int>): List<Track> = when (mode) {
    "Artista" -> list.sortedWith { a, b -> com.saulpichardo.sonora.data.collator.compare(a.artist, b.artist) }
    "Recientes" -> list.sortedByDescending { it.modified }
    "Duración" -> list.sortedByDescending { it.durationMs }
    "Más escuchadas" -> list.sortedByDescending { counts[it.id] ?: 0 }
    else -> list
}

// ---------- Biblioteca ----------

@Composable
private fun LibraryHeader(vm: MainViewModel, ui: UiHost, hPad: androidx.compose.ui.unit.Dp) {
    Column(Modifier.padding(horizontal = hPad)) {
        PageHeader("Tu biblioteca", null)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LibSection.entries.forEach { sec ->
                FilterChip(
                    selected = vm.libSection == sec,
                    onClick = { vm.libSection = sec },
                    label = { Text(sec.label) },
                    shape = RoundedCornerShape(50),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
            }
            if (vm.libSection == LibSection.Albums || vm.libSection == LibSection.Songs) {
                val isAlbums = vm.libSection == LibSection.Albums
                val current = if (isAlbums) vm.albumSort else vm.songSort
                TextButton(onClick = {
                    ui.sheet = SheetSpec(
                        title = "Ordenar por",
                        subtitle = current,
                        showArt = false,
                        options = (if (isAlbums) ALBUM_SORTS else SONG_SORTS).map { m ->
                            SheetOption(if (m == current) Icons.Rounded.Check else Icons.Rounded.Sort, m) {
                                if (isAlbums) vm.setAlbumSortMode(m) else vm.setSongSortMode(m)
                            }
                        },
                    )
                }) {
                    Icon(Icons.Rounded.SwapVert, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(current)
                }
            }
        }
        Spacer(Modifier.padding(top = 6.dp))
    }
}

@Composable
fun LibraryScreen(
    vm: MainViewModel,
    lib: LibraryState,
    playlists: List<Playlist>,
    ps: PlayerState,
    ui: UiHost,
    onPickFolder: () -> Unit,
) {
    if (!lib.loaded) return
    val header: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { pad -> LibraryHeader(vm, ui, pad) }
    if (lib.tracks.isEmpty() && vm.libSection != LibSection.Playlists) {
        Column(Modifier.fillMaxSize()) {
            header(16.dp)
            EmptyLibrary(onPickFolder)
        }
        return
    }
    when (vm.libSection) {
        LibSection.Playlists -> PlaylistsSection(vm, lib, playlists, ui, header)
        LibSection.Albums -> AlbumsSection(vm, lib, header)
        LibSection.Songs -> SongsSection(vm, lib, ps, ui, header)
        LibSection.Artists -> ArtistsSection(vm, lib, header)
    }
}

@Composable
private fun AlbumsSection(vm: MainViewModel, lib: LibraryState, header: @Composable (androidx.compose.ui.unit.Dp) -> Unit) {
    val albums = remember(lib, vm.albumSort) { sortAlbums(lib.albums, vm.albumSort) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(148.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { header(0.dp) }
        items(albums, key = { it.key }) { a ->
            AlbumCard(a) { vm.navigate(Screen.AlbumDetail(a.key)) }
        }
    }
}

@Composable
private fun SongsSection(vm: MainViewModel, lib: LibraryState, ps: PlayerState, ui: UiHost, header: @Composable (androidx.compose.ui.unit.Dp) -> Unit) {
    val stats by vm.stats.collectAsState()
    val list = remember(lib, vm.songSort, stats) { sortSongs(lib.songs, vm.songSort, stats.counts) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { header(16.dp) }
        item {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(Icons.Rounded.Shuffle, "Aleatorio", accent = true) { vm.playTracks(list, -1, true, "Canciones") }
                PillButton(Icons.Rounded.PlayArrow, "Reproducir") { vm.playTracks(list, -1, null, "Canciones") }
                Text(
                    songsLabel(list.size),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically).padding(start = 4.dp),
                    fontSize = 13.sp,
                )
            }
        }
        itemsIndexed(list, key = { _, t -> t.id }) { i, t ->
            SongRow(
                track = t,
                playing = ps.currentId == t.id,
                subtitle = "${t.artist} · ${t.album}",
                onClick = { vm.playTracks(list, i, null, "Canciones") },
                onMore = { songMenu(vm, ui, t) },
            ) { CoverArt(t.cover, t.album, Modifier.size(46.dp), 6.dp, 16.sp) }
        }
    }
}

@Composable
private fun ArtistsSection(vm: MainViewModel, lib: LibraryState, header: @Composable (androidx.compose.ui.unit.Dp) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { header(16.dp) }
        items(lib.artists, key = { it.key }) { a ->
            ListRow(
                title = a.name,
                subtitle = songsLabel(a.tracks.size),
                onClick = { vm.navigate(Screen.ArtistDetail(a.key)) },
            ) { CoverArt(a.cover, a.name, Modifier.size(56.dp), 200.dp, 20.sp) }
        }
    }
}

fun sortedPlaylists(all: List<Playlist>): List<Playlist> =
    all.filter { it.id == FAV_ID } + all.filter { it.id != FAV_ID }.sortedByDescending { it.updated }

@Composable
private fun PlaylistsSection(
    vm: MainViewModel,
    lib: LibraryState,
    playlists: List<Playlist>,
    ui: UiHost,
    header: @Composable (androidx.compose.ui.unit.Dp) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { header(16.dp) }
        item {
            ListRow(
                title = "Crear playlist",
                subtitle = null,
                onClick = {
                    ui.nameDialog = NameDialogSpec("Nueva playlist", "", "Crear") { name ->
                        val id = vm.createPlaylist(name)
                        vm.navigate(Screen.PlaylistDetail(id))
                    }
                },
            ) { IconTile(Icons.Rounded.Add) }
        }
        item {
            ListRow(
                title = "Importar de Spotify",
                subtitle = "Arma la playlist con tus canciones",
                onClick = { ui.spotifyDialog = true },
            ) { IconTile(Icons.Rounded.CloudDownload) }
        }
        item {
            ListRow(
                title = "Importar archivo .m3u",
                subtitle = null,
                onClick = { ui.onImportM3u() },
            ) { IconTile(Icons.Rounded.FileUpload) }
        }
        items(sortedPlaylists(playlists), key = { it.id }) { p ->
            val count = p.trackIds.count { lib.byId.containsKey(it) }
            ListRow(
                title = p.name,
                subtitle = "Playlist · ${songsLabel(count)}",
                onClick = { vm.navigate(Screen.PlaylistDetail(p.id)) },
            ) { PlaylistArt(p, lib, Modifier.size(56.dp)) }
        }
    }
}

@Composable
private fun IconTile(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Box(
        Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) }
}

// ---------- Álbum ----------

fun albumMenu(vm: MainViewModel, ui: UiHost, album: Album) {
    ui.sheet = SheetSpec(
        title = album.title,
        subtitle = album.artist,
        cover = album.cover,
        seed = album.title,
        options = listOf(
            SheetOption(Icons.Rounded.QueueMusic, "Reproducir a continuación") { vm.playNext(album.tracks) },
            SheetOption(Icons.Rounded.PlaylistAdd, "Añadir a playlist") { ui.addToPlaylist = album.tracks.map { it.id } },
        ),
    )
}

@Composable
fun AlbumDetailScreen(vm: MainViewModel, lib: LibraryState, key: String, ps: PlayerState, ui: UiHost) {
    val album = lib.albumMap[key]
    if (album == null) {
        LaunchedEffect(key) { vm.back() }
        return
    }
    val list = album.tracks
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            val info = buildList {
                add(album.artist)
                if (album.year > 0) add("${album.year}")
                add(songsLabel(list.size))
                if (album.durationMs > 0) add(fmtLong(album.durationMs))
            }.joinToString(" · ")
            DetailHeader(
                seed = album.title,
                cover = album.cover,
                eyebrow = if (list.size == 1) "Sencillo" else "Álbum",
                title = album.title,
                subtitle = info,
                onBack = { vm.back() },
                onMore = { albumMenu(vm, ui, album) },
                onPlay = { vm.playTracks(list, -1, null, album.title) },
                onShuffle = { vm.playTracks(list, -1, true, album.title) },
            ) { m -> CoverArt(album.cover, album.title, m, 12.dp, 72.sp) }
        }
        itemsIndexed(list, key = { _, t -> t.id }) { i, t ->
            val playing = ps.currentId == t.id
            SongRow(
                track = t,
                playing = playing,
                subtitle = t.artist,
                onClick = { vm.playTracks(list, i, null, album.title) },
                onMore = { songMenu(vm, ui, t) },
            ) { TrackNumber(if (t.trackNo > 0) t.trackNo else i + 1, playing) }
        }
    }
}

// ---------- Playlist ----------

@Composable
fun PlaylistDetailScreen(
    vm: MainViewModel,
    lib: LibraryState,
    id: String,
    playlists: List<Playlist>,
    ps: PlayerState,
    ui: UiHost,
) {
    val pl = playlists.firstOrNull { it.id == id }
    if (pl == null) {
        LaunchedEffect(id) { vm.back() }
        return
    }
    var reorder by remember(id) { mutableStateOf(false) }
    val list = pl.trackIds.mapNotNull { lib.byId[it] }
    val isFav = pl.id == FAV_ID
    val duration = list.sumOf { it.durationMs }
    val moreMenu = {
        val opts = mutableListOf(
            SheetOption(Icons.Rounded.QueueMusic, "Reproducir a continuación") { vm.playNext(list) },
            SheetOption(Icons.Rounded.SwapVert, "Cambiar el orden") { reorder = true },
            SheetOption(Icons.Rounded.FileDownload, "Exportar como .m3u") { ui.onExportM3u(pl.id, pl.name) },
        )
        if (!isFav) {
            opts += SheetOption(Icons.Rounded.Edit, "Cambiar nombre") {
                ui.nameDialog = NameDialogSpec("Cambiar nombre", pl.name, "Guardar") { vm.renamePlaylist(pl.id, it) }
            }
            opts += SheetOption(Icons.Rounded.Delete, "Eliminar playlist", danger = true) {
                ui.confirm = ConfirmSpec("¿Eliminar “${pl.name}”?", "Las canciones seguirán en tu biblioteca.", "Eliminar") {
                    vm.deletePlaylist(pl.id)
                }
            }
        }
        ui.sheet = SheetSpec(
            title = pl.name,
            subtitle = "Playlist · ${songsLabel(list.size)}",
            showArt = false,
            options = opts,
        )
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            val first = list.firstOrNull()
            DetailHeader(
                seed = if (isFav) "Tus me gusta favoritas" else pl.name,
                cover = if (isFav) null else first?.cover,
                eyebrow = "Playlist",
                title = pl.name,
                subtitle = songsLabel(list.size) + if (duration > 0) " · " + fmtLong(duration) else "",
                onBack = { vm.back() },
                onMore = moreMenu,
                onPlay = if (list.isEmpty()) null else ({ vm.playTracks(list, -1, null, pl.name) }),
                onShuffle = if (list.isEmpty()) null else ({ vm.playTracks(list, -1, true, pl.name) }),
            ) { m -> PlaylistArt(pl, lib, m, 12.dp, 72.dp) }
        }
        if (reorder) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Usa las flechas para mover las canciones",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { reorder = false }) { Text("Listo") }
                }
            }
        }
        if (list.isEmpty()) {
            item {
                Text(
                    if (isFav) "Toca el ♥ en cualquier canción para guardarla aquí."
                    else "Esta playlist está vacía. Toca ⋮ en una canción y elige “Añadir a playlist”.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
        itemsIndexed(list, key = { _, t -> t.id }) { i, t ->
            if (reorder) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CoverArt(t.cover, t.album, Modifier.size(42.dp), 6.dp, 15.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                    IconButton(onClick = { vm.movePlaylistItem(pl.id, i, i - 1) }, enabled = i > 0) {
                        Icon(Icons.Rounded.KeyboardArrowUp, "Subir")
                    }
                    IconButton(onClick = { vm.movePlaylistItem(pl.id, i, i + 1) }, enabled = i < list.size - 1) {
                        Icon(Icons.Rounded.KeyboardArrowDown, "Bajar")
                    }
                }
            } else {
                SongRow(
                    track = t,
                    playing = ps.currentId == t.id,
                    subtitle = "${t.artist} · ${t.album}",
                    onClick = { vm.playTracks(list, i, null, pl.name) },
                    onMore = { songMenu(vm, ui, t, pl.id) },
                ) { CoverArt(t.cover, t.album, Modifier.size(46.dp), 6.dp, 16.sp) }
            }
        }
    }
}

// ---------- Artista ----------

@Composable
fun ArtistDetailScreen(vm: MainViewModel, lib: LibraryState, key: String, ps: PlayerState, ui: UiHost) {
    val artist = lib.artistMap[key]
    if (artist == null) {
        LaunchedEffect(key) { vm.back() }
        return
    }
    val list = artist.tracks
    val albums = remember(artist, lib) {
        lib.albums.filter { al -> al.tracks.size > 1 && al.tracks.any { t -> t.artists.any { it.lowercase() == key } } }
    }
    val duration = list.sumOf { it.durationMs }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            DetailHeader(
                seed = artist.name,
                cover = artist.cover,
                eyebrow = "Artista",
                title = artist.name,
                subtitle = songsLabel(list.size) + if (duration > 0) " · " + fmtLong(duration) else "",
                onBack = { vm.back() },
                onMore = {
                    ui.sheet = SheetSpec(
                        title = artist.name,
                        subtitle = songsLabel(list.size),
                        cover = artist.cover,
                        seed = artist.name,
                        options = listOf(
                            SheetOption(Icons.Rounded.QueueMusic, "Reproducir a continuación") { vm.playNext(list) },
                            SheetOption(Icons.Rounded.PlaylistAdd, "Añadir todo a playlist") { ui.addToPlaylist = list.map { it.id } },
                        ),
                    )
                },
                onPlay = { vm.playTracks(list, -1, null, artist.name) },
                onShuffle = { vm.playTracks(list, -1, true, artist.name) },
            ) { m -> CoverArt(artist.cover, artist.name, m, 200.dp, 72.sp) }
        }
        if (albums.isNotEmpty()) {
            item { SectionTitle("Álbumes") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(albums, key = { it.key }) { a ->
                        AlbumCard(a, Modifier.width(130.dp)) { vm.navigate(Screen.AlbumDetail(a.key)) }
                    }
                }
            }
            item { SectionTitle("Canciones") }
        }
        itemsIndexed(list, key = { _, t -> t.id }) { i, t ->
            SongRow(
                track = t,
                playing = ps.currentId == t.id,
                subtitle = t.artist,
                onClick = { vm.playTracks(list, i, null, artist.name) },
                onMore = { songMenu(vm, ui, t) },
            ) { CoverArt(t.cover, t.album, Modifier.size(46.dp), 6.dp, 16.sp) }
        }
    }
}

// ---------- Buscar ----------

@Composable
fun SearchScreen(vm: MainViewModel, lib: LibraryState, ps: PlayerState, ui: UiHost) {
    val q = vm.query
    val nq = remember(q) { norm(q).trim() }
    val artists = remember(nq, lib) {
        if (nq.isEmpty()) emptyList()
        else lib.artistSearch.asSequence().filter { it.second.contains(nq) }.map { it.first }.take(8).toList()
    }
    val albums = remember(nq, lib) {
        if (nq.isEmpty()) emptyList()
        else lib.albumSearch.asSequence().filter { it.second.contains(nq) }.map { it.first }.take(20).toList()
    }
    val songs = remember(nq, lib) {
        if (nq.isEmpty()) emptyList()
        else lib.songSearch.asSequence().filter { it.second.contains(nq) }.map { it.first }.take(200).toList()
    }
    val ctxName = "Búsqueda “${q.trim()}”"

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column {
                Box(Modifier.padding(horizontal = 16.dp)) { PageHeader("Buscar", null) }
                TextField(
                    value = q,
                    onValueChange = { vm.query = it },
                    placeholder = { Text(if (vm.searchJamendo) "Busca música gratis para descargar" else "Canciones, artistas o álbumes") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = {
                        if (q.isNotEmpty()) {
                            IconButton(onClick = { vm.query = "" }) { Icon(Icons.Rounded.Close, "Borrar") }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = {
                        if (vm.searchJamendo) vm.jamendoSearch(q)
                    }),
                    shape = RoundedCornerShape(12.dp),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
                Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !vm.searchJamendo,
                        onClick = { vm.searchJamendo = false },
                        label = { Text("Mi música") },
                        shape = RoundedCornerShape(50),
                    )
                    FilterChip(
                        selected = vm.searchJamendo,
                        onClick = {
                            vm.searchJamendo = true
                            if (vm.jamendoResults.isEmpty()) vm.jamendoSearch(q)
                        },
                        label = { Text("Música gratis (Jamendo)") },
                        shape = RoundedCornerShape(50),
                    )
                }
            }
        }

        if (vm.searchJamendo) {
            item {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Música con licencia libre. Lo que descargues entra solo a tu biblioteca. " +
                            "Se guarda dentro de Sonora: si desinstalas la app, esas canciones se borran.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { vm.jamendoSearch(q) }) { Text("Buscar") }
                }
            }
            if (vm.jamendoBusy) {
                item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
            }
            vm.jamendoError?.let { err ->
                item { Text(err, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp)) }
            }
            items(vm.jamendoResults, key = { "j_" + it.id }) { j ->
                val state = vm.downloads[j.id]
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(6.dp))) {
                        coil.compose.AsyncImage(
                            model = j.image,
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(j.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        Text(
                            "${j.artist} · ${fmtTime(j.durationSec * 1000L)}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                        )
                    }
                    when (state) {
                        DlState.Downloading -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        }
                        DlState.Done -> Icon(Icons.Rounded.DownloadDone, "Descargada", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(12.dp))
                        DlState.Failed -> IconButton(onClick = { vm.downloadJamendo(j) }) {
                            Icon(Icons.Rounded.ErrorOutline, "Reintentar", tint = MaterialTheme.colorScheme.error)
                        }
                        null -> IconButton(onClick = { vm.downloadJamendo(j) }) { Icon(Icons.Rounded.Download, "Descargar") }
                    }
                }
            }
            return@LazyColumn
        }

        if (nq.isNotEmpty() && artists.isEmpty() && albums.isEmpty() && songs.isEmpty()) {
            item {
                Text("Sin resultados para “${q.trim()}”.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))
            }
        }
        if (nq.isEmpty()) {
            item {
                Text(
                    if (lib.tracks.isEmpty()) "Primero agrega una carpeta de música." else "Busca entre tus ${songsLabel(lib.tracks.size)}.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
        if (artists.isNotEmpty()) {
            item { SectionTitle("Artistas") }
            items(artists, key = { "a_" + it.key }) { a ->
                ListRow(
                    title = a.name,
                    subtitle = "Artista · ${songsLabel(a.tracks.size)}",
                    onClick = { vm.navigate(Screen.ArtistDetail(a.key)) },
                ) { CoverArt(a.cover, a.name, Modifier.size(52.dp), 200.dp, 18.sp) }
            }
        }
        if (albums.isNotEmpty()) {
            item { SectionTitle("Álbumes") }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(albums, key = { it.key }) { a ->
                        AlbumCard(a, Modifier.width(130.dp)) { vm.navigate(Screen.AlbumDetail(a.key)) }
                    }
                }
            }
        }
        if (songs.isNotEmpty()) {
            item { SectionTitle("Canciones") }
            itemsIndexed(songs, key = { _, t -> "s_" + t.id }) { i, t ->
                SongRow(
                    track = t,
                    playing = ps.currentId == t.id,
                    subtitle = "${t.artist} · ${t.album}",
                    onClick = { vm.playTracks(songs, i, null, ctxName) },
                    onMore = { songMenu(vm, ui, t) },
                ) { CoverArt(t.cover, t.album, Modifier.size(46.dp), 6.dp, 16.sp) }
            }
        }
    }
}
