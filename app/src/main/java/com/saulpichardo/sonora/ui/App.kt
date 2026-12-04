package com.saulpichardo.sonora.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.saulpichardo.sonora.MainViewModel
import com.saulpichardo.sonora.Screen
import com.saulpichardo.sonora.data.FAV_ID
import com.saulpichardo.sonora.data.ScanState
import com.saulpichardo.sonora.data.Track
import kotlinx.coroutines.delay

// ---------- Estado de hojas y diálogos ----------

data class SheetOption(
    val icon: ImageVector,
    val label: String,
    val danger: Boolean = false,
    val action: () -> Unit,
)

data class SheetSpec(
    val title: String,
    val subtitle: String? = null,
    val cover: String? = null,
    val seed: String = title,
    val showArt: Boolean = true,
    val options: List<SheetOption>,
)

data class NameDialogSpec(val title: String, val initial: String, val confirm: String, val onDone: (String) -> Unit)

data class ConfirmSpec(val title: String, val message: String, val confirm: String, val onConfirm: () -> Unit)

class UiHost {
    var sheet by mutableStateOf<SheetSpec?>(null)
    var addToPlaylist by mutableStateOf<List<String>?>(null)
    var nameDialog by mutableStateOf<NameDialogSpec?>(null)
    var confirm by mutableStateOf<ConfirmSpec?>(null)
    var showLibrary by mutableStateOf(false)
}

fun songMenu(vm: MainViewModel, ui: UiHost, t: Track, playlistId: String? = null) {
    val fav = vm.isFav(t.id)
    val options = mutableListOf(
        SheetOption(
            if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            if (fav) "Quitar de Tus me gusta" else "Añadir a Tus me gusta",
        ) { vm.toggleFav(t.id) },
        SheetOption(Icons.Rounded.PlaylistAdd, "Añadir a playlist") { ui.addToPlaylist = listOf(t.id) },
        SheetOption(Icons.Rounded.QueueMusic, "Reproducir a continuación") { vm.playNext(listOf(t)) },
        SheetOption(Icons.Rounded.Album, "Ir al álbum") {
            vm.nowPlaying = false
            vm.navigate(Screen.AlbumDetail(t.albumKey))
        },
    )
    t.artists.take(4).forEach { name ->
        options += SheetOption(Icons.Rounded.Person, "Ir a $name") {
            vm.nowPlaying = false
            vm.navigate(Screen.ArtistDetail(name.lowercase()))
        }
    }
    if (playlistId != null && playlistId != FAV_ID) {
        options += SheetOption(Icons.Rounded.Close, "Quitar de esta playlist", danger = true) {
            vm.removeFromPlaylist(playlistId, t.id)
        }
    }
    ui.sheet = SheetSpec(t.title, t.artist, t.cover, t.album, options = options)
}

private fun folderLabel(folder: String): String = try {
    val id = DocumentsContract.getTreeDocumentId(Uri.parse(folder))
    val path = id.substringAfter(':', "")
    val place = if (id.startsWith("primary")) "Memoria interna" else "Tarjeta SD"
    if (path.isEmpty()) place else "$place / $path"
} catch (e: Exception) {
    folder
}

// ---------- App ----------

@Composable
fun SonoraApp(vm: MainViewModel, dark: Boolean) {
    val lib by vm.library.collectAsState()
    val ps by vm.player.collectAsState()
    val pos by vm.position.collectAsState()
    val playlists by vm.playlists.collectAsState()
    val folders by vm.folders.collectAsState()
    val scan by vm.scan.collectAsState()
    val ui = remember { UiHost() }
    val context = LocalContext.current

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.addFolder(uri)
    }
    val onPickFolder: () -> Unit = { pickFolder.launch(null) }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val current = ps.currentId?.let { lib.byId[it] }
    val favIds = playlists.firstOrNull { it.id == FAV_ID }?.trackIds ?: emptyList()
    val currentFav = current != null && current.id in favIds
    val screen = vm.stack.last()
    val root = vm.stack.first()

    BackHandler(enabled = vm.nowPlaying || vm.stack.size > 1) {
        if (vm.nowPlaying) vm.nowPlaying = false else vm.back()
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                Column(Modifier.background(MaterialTheme.colorScheme.background)) {
                    if (current != null) {
                        MiniPlayer(
                            track = current,
                            ps = ps,
                            position = pos,
                            isFav = currentFav,
                            onOpen = { vm.nowPlaying = true },
                            onToggle = { vm.togglePlay() },
                            onFav = { vm.toggleFav(current.id) },
                        )
                    }
                    NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
                        val tabs: List<Triple<Screen, ImageVector, String>> = listOf(
                            Triple(Screen.Albums, Icons.Rounded.Album, "Álbumes"),
                            Triple(Screen.Songs, Icons.Rounded.MusicNote, "Canciones"),
                            Triple(Screen.Artists, Icons.Rounded.Person, "Artistas"),
                            Triple(Screen.Playlists, Icons.Rounded.QueueMusic, "Playlists"),
                            Triple(Screen.Search, Icons.Rounded.Search, "Buscar"),
                        )
                        tabs.forEach { (tab, icon, label) ->
                            NavigationBarItem(
                                selected = root == tab,
                                onClick = {
                                    vm.nowPlaying = false
                                    vm.selectTab(tab)
                                },
                                icon = { Icon(icon, null) },
                                label = { Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = Color.Transparent,
                                    selectedIconColor = MaterialTheme.colorScheme.onBackground,
                                    selectedTextColor = MaterialTheme.colorScheme.onBackground,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                        }
                    }
                }
            },
        ) { inner ->
            Column(Modifier.fillMaxSize().padding(inner)) {
                if (vm.stack.size == 1) {
                    TopBar(dark = dark, onToggleTheme = { vm.toggleTheme(dark) }, onLibrary = { ui.showLibrary = true })
                }
                scan?.let { ScanBanner(it) }
                Box(Modifier.weight(1f)) {
                    when (screen) {
                        Screen.Albums -> AlbumsScreen(vm, lib, onPickFolder)
                        Screen.Songs -> SongsScreen(vm, lib, ps, ui, onPickFolder)
                        Screen.Playlists -> PlaylistsScreen(vm, lib, playlists, ui)
                        Screen.Search -> SearchScreen(vm, lib, ps, ui)
                        Screen.Artists -> ArtistsScreen(vm, lib, onPickFolder)
                        is Screen.ArtistDetail -> ArtistDetailScreen(vm, lib, screen.key, ps, ui)
                        is Screen.AlbumDetail -> AlbumDetailScreen(vm, lib, screen.key, ps, ui)
                        is Screen.PlaylistDetail -> PlaylistDetailScreen(vm, lib, screen.id, playlists, ps, ui)
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = vm.nowPlaying && current != null,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) {
            if (current != null) {
                NowPlaying(
                    vm = vm,
                    lib = lib,
                    track = current,
                    ps = ps,
                    position = pos,
                    isFav = currentFav,
                    ui = ui,
                    onClose = { vm.nowPlaying = false },
                )
            }
        }
    }

    // ---------- Hojas y diálogos ----------

    ui.sheet?.let { spec -> OptionsSheet(spec) { ui.sheet = null } }

    ui.addToPlaylist?.let { ids ->
        val options = listOf(
            SheetOption(Icons.Rounded.Add, "Nueva playlist") {
                ui.nameDialog = NameDialogSpec("Nueva playlist", "", "Crear") { name ->
                    val id = vm.createPlaylist(name)
                    vm.addToPlaylist(id, ids)
                }
            },
        ) + sortedPlaylists(playlists).filter { it.id != FAV_ID }.map { p ->
            SheetOption(Icons.Rounded.QueueMusic, p.name) { vm.addToPlaylist(p.id, ids) }
        }
        OptionsSheet(
            SheetSpec(title = "Añadir a playlist", subtitle = songsLabel(ids.size), showArt = false, options = options),
        ) { ui.addToPlaylist = null }
    }

    ui.nameDialog?.let { spec -> NameDialog(spec) { ui.nameDialog = null } }

    ui.confirm?.let { spec ->
        AlertDialog(
            onDismissRequest = { ui.confirm = null },
            title = { Text(spec.title) },
            text = { Text(spec.message) },
            confirmButton = {
                TextButton(onClick = {
                    ui.confirm = null
                    spec.onConfirm()
                }) { Text(spec.confirm, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { ui.confirm = null }) { Text("Cancelar") } },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
    }

    if (ui.showLibrary) {
        LibrarySheet(
            vm = vm,
            folders = folders,
            songCount = lib.tracks.size,
            albumCount = lib.albums.size,
            dark = dark,
            onPickFolder = onPickFolder,
            onRemoveFolder = { f ->
                ui.confirm = ConfirmSpec(
                    "¿Quitar esta carpeta?",
                    "Sus canciones saldrán de la biblioteca. Tus archivos no se borran.",
                    "Quitar",
                ) { vm.removeFolder(f) }
            },
            onDismiss = { ui.showLibrary = false },
        )
    }
}

@Composable
private fun TopBar(dark: Boolean, onToggleTheme: () -> Unit, onLibrary: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text("Sonora", fontWeight = FontWeight.Bold, fontSize = 21.sp, modifier = Modifier.weight(1f))
        IconButton(onClick = onToggleTheme) {
            Icon(if (dark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode, "Cambiar tema")
        }
        IconButton(onClick = onLibrary) { Icon(Icons.Rounded.LibraryMusic, "Biblioteca y carpetas") }
    }
}

@Composable
private fun ScanBanner(s: ScanState) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
            Text(
                if (s.total > 0) "Leyendo tu música… ${s.done}/${s.total}" else "Buscando canciones…",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (s.total > 0) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { s.done.toFloat() / s.total },
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(2.dp)),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionsSheet(spec: SheetSpec, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (spec.showArt) {
                    CoverArt(spec.cover, spec.seed, Modifier.size(48.dp), 6.dp, 18.sp)
                    Spacer(Modifier.width(14.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(spec.title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    spec.subtitle?.let {
                        Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
            spec.options.forEach { o ->
                SheetRow(o.icon, o.label, o.danger) {
                    onDismiss()
                    o.action()
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun SheetRow(icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (danger) color else MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(20.dp))
        Text(label, color = color, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NameDialog(spec: NameDialogSpec, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(spec.initial) }
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(spec.title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(60) },
                singleLine = true,
                placeholder = { Text("Nombre de la playlist") },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank(),
                onClick = {
                    onDismiss()
                    spec.onDone(text.trim())
                },
            ) { Text(spec.confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    )
    LaunchedEffect(Unit) {
        delay(150)
        runCatching { focus.requestFocus() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibrarySheet(
    vm: MainViewModel,
    folders: List<String>,
    songCount: Int,
    albumCount: Int,
    dark: Boolean,
    onPickFolder: () -> Unit,
    onRemoveFolder: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(horizontal = 24.dp)) {
                Text("Tu biblioteca", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text(
                    "${songsLabel(songCount)} · $albumCount álbumes",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    "CARPETAS",
                    fontSize = 11.sp,
                    letterSpacing = 1.4.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (folders.isEmpty()) {
                Text(
                    "Todavía no has agregado ninguna carpeta.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
                )
            }
            folders.forEach { f ->
                Row(
                    Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(16.dp))
                    Text(folderLabel(f), modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = { onRemoveFolder(f) }) {
                        Icon(Icons.Rounded.Close, "Quitar carpeta", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
            SheetRow(Icons.Rounded.CreateNewFolder, "Agregar carpeta de música") {
                onDismiss()
                onPickFolder()
            }
            if (folders.isNotEmpty()) {
                SheetRow(Icons.Rounded.Refresh, "Actualizar biblioteca") {
                    onDismiss()
                    vm.rescan()
                }
            }
            SheetRow(
                if (dark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                if (dark) "Cambiar a tema claro" else "Cambiar a tema oscuro",
            ) { vm.toggleTheme(dark) }
            Spacer(Modifier.height(20.dp))
        }
    }
}
