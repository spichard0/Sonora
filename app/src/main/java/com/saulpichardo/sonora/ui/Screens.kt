package com.saulpichardo.sonora.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saulpichardo.sonora.MainViewModel
import com.saulpichardo.sonora.PlayerState
import com.saulpichardo.sonora.Screen
import com.saulpichardo.sonora.data.Album
import com.saulpichardo.sonora.data.FAV_ID
import com.saulpichardo.sonora.data.LibraryState
import com.saulpichardo.sonora.data.Playlist

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        fontSize = 19.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 10.dp),
    )
}

// ---------- Álbumes ----------

@Composable
fun AlbumsScreen(vm: MainViewModel, lib: LibraryState, onPickFolder: () -> Unit) {
    if (!lib.loaded) return
    if (lib.tracks.isEmpty()) {
        EmptyLibrary(onPickFolder)
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(148.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            PageHeader("Álbumes", "${lib.albums.size}") {
                PillButton(Icons.Rounded.Shuffle, "Aleatorio", accent = true) {
                    vm.playTracks(lib.songs, -1, true, "Tu biblioteca")
                }
            }
        }
        items(lib.albums, key = { it.key }) { a ->
            AlbumCard(a) { vm.navigate(Screen.AlbumDetail(a.key)) }
        }
    }
}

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
                eyebrow = "Álbum",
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

// ---------- Canciones ----------

@Composable
fun SongsScreen(vm: MainViewModel, lib: LibraryState, ps: PlayerState, ui: UiHost, onPickFolder: () -> Unit) {
    if (!lib.loaded) return
    if (lib.tracks.isEmpty()) {
        EmptyLibrary(onPickFolder)
        return
    }
    val list = lib.songs
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Box(Modifier.padding(horizontal = 16.dp)) {
                PageHeader("Canciones", "${list.size}") {
                    PillButton(Icons.Rounded.Shuffle, "Aleatorio", accent = true) { vm.playTracks(list, -1, true, "Canciones") }
                    PillButton(Icons.Rounded.PlayArrow, "Reproducir") { vm.playTracks(list, -1, null, "Canciones") }
                }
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

// ---------- Playlists ----------

fun sortedPlaylists(all: List<Playlist>): List<Playlist> =
    all.filter { it.id == FAV_ID } + all.filter { it.id != FAV_ID }.sortedByDescending { it.updated }

@Composable
fun PlaylistsScreen(vm: MainViewModel, lib: LibraryState, playlists: List<Playlist>, ui: UiHost) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Box(Modifier.padding(horizontal = 16.dp)) { PageHeader("Playlists", null) } }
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
            ) {
                Box(
                    Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary) }
            }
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
    val list = pl.trackIds.mapNotNull { lib.byId[it] }
    val isFav = pl.id == FAV_ID
    val duration = list.sumOf { it.durationMs }
    val moreMenu = {
        ui.sheet = SheetSpec(
            title = pl.name,
            subtitle = "Playlist · ${songsLabel(list.size)}",
            cover = null,
            seed = pl.name,
            showArt = false,
            options = listOf(
                SheetOption(Icons.Rounded.QueueMusic, "Reproducir a continuación") { vm.playNext(list) },
                SheetOption(Icons.Rounded.Edit, "Cambiar nombre") {
                    ui.nameDialog = NameDialogSpec("Cambiar nombre", pl.name, "Guardar") { vm.renamePlaylist(pl.id, it) }
                },
                SheetOption(Icons.Rounded.Delete, "Eliminar playlist", danger = true) {
                    ui.confirm = ConfirmSpec(
                        "¿Eliminar “${pl.name}”?",
                        "Las canciones seguirán en tu biblioteca.",
                        "Eliminar",
                    ) { vm.deletePlaylist(pl.id) }
                },
            ),
        )
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            DetailHeader(
                seed = if (isFav) "Tus me gusta favoritas" else pl.name,
                eyebrow = "Playlist",
                title = pl.name,
                subtitle = songsLabel(list.size) + if (duration > 0) " · " + fmtLong(duration) else "",
                onBack = { vm.back() },
                onMore = if (isFav) null else moreMenu,
                onPlay = if (list.isEmpty()) null else ({ vm.playTracks(list, -1, null, pl.name) }),
                onShuffle = if (list.isEmpty()) null else ({ vm.playTracks(list, -1, true, pl.name) }),
            ) { m -> PlaylistArt(pl, lib, m, 12.dp, 72.dp) }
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

// ---------- Buscar ----------

@Composable
fun SearchScreen(vm: MainViewModel, lib: LibraryState, ps: PlayerState, ui: UiHost) {
    val q = vm.query
    val nq = remember(q) { norm(q).trim() }
    val albums = remember(nq, lib) {
        if (nq.isEmpty()) emptyList() else lib.albums.filter { norm(it.title + " " + it.artist).contains(nq) }.take(20)
    }
    val artists = remember(nq, lib) {
        if (nq.isEmpty()) emptyList() else lib.artists.filter { norm(it.name).contains(nq) }.take(8)
    }
    val songs = remember(nq, lib) {
        if (nq.isEmpty()) emptyList()
        else lib.songs.filter { norm("${it.title} ${it.artist} ${it.album}").contains(nq) }.take(200)
    }
    val ctxName = "Búsqueda “${q.trim()}”"

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
          Column {
            Box(Modifier.padding(horizontal = 16.dp)) { PageHeader("Buscar", null) }
            TextField(
                value = q,
                onValueChange = { vm.query = it },
                placeholder = { Text("Canciones, artistas o álbumes") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (q.isNotEmpty()) {
                        IconButton(onClick = { vm.query = "" }) { Icon(Icons.Rounded.Close, "Borrar") }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
          }
        }
        if (nq.isNotEmpty() && artists.isEmpty() && albums.isEmpty() && songs.isEmpty()) {
            item {
                Text(
                    "Sin resultados para “${q.trim()}”.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
        if (nq.isEmpty()) {
            item {
                Text(
                    if (lib.tracks.isEmpty()) "Primero agrega una carpeta de música."
                    else "Busca entre tus ${songsLabel(lib.tracks.size)}.",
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
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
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

// ---------- Artistas ----------

@Composable
fun ArtistsScreen(vm: MainViewModel, lib: LibraryState, onPickFolder: () -> Unit) {
    if (!lib.loaded) return
    if (lib.tracks.isEmpty()) {
        EmptyLibrary(onPickFolder)
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Box(Modifier.padding(horizontal = 16.dp)) { PageHeader("Artistas", "${lib.artists.size}") } }
        items(lib.artists, key = { it.key }) { a ->
            ListRow(
                title = a.name,
                subtitle = songsLabel(a.tracks.size),
                onClick = { vm.navigate(Screen.ArtistDetail(a.key)) },
            ) { CoverArt(a.cover, a.name, Modifier.size(56.dp), 200.dp, 20.sp) }
        }
    }
}

@Composable
fun ArtistDetailScreen(vm: MainViewModel, lib: LibraryState, key: String, ps: PlayerState, ui: UiHost) {
    val artist = lib.artistMap[key]
    if (artist == null) {
        LaunchedEffect(key) { vm.back() }
        return
    }
    val list = artist.tracks
    // Álbumes de verdad (más de una canción) donde participa el artista
    val albums = remember(artist, lib) {
        lib.albums.filter { al -> al.tracks.size > 1 && al.tracks.any { t -> t.artists.any { it.lowercase() == key } } }
    }
    val duration = list.sumOf { it.durationMs }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            DetailHeader(
                seed = artist.name,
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
