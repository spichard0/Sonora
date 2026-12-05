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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Podcasts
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
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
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
    var spotifyDialog by mutableStateOf(false)
    var editTrack by mutableStateOf<Track?>(null)
    var pickedCover by mutableStateOf<Uri?>(null)

    // Acciones que abren selectores de archivos (se asignan en SonoraApp)
    var onImportM3u: () -> Unit = {}
    var onExportM3u: (String, String) -> Unit = { _, _ -> }
    var onBackup: () -> Unit = {}
    var onRestore: () -> Unit = {}
    var onPickCover: () -> Unit = {}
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
        SheetOption(Icons.Rounded.Edit, "Editar información") {
            ui.pickedCover = null
            ui.editTrack = t
        },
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

fun folderLabel(folder: String): String = try {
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

    // ---------- Selectores de archivos ----------
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.addFolder(uri)
    }
    val onPickFolder: () -> Unit = { pickFolder.launch(null) }

    var exportPlaylistId by remember { mutableStateOf<String?>(null) }
    val exportM3u = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        val id = exportPlaylistId
        if (uri != null && id != null) vm.exportM3u(id, uri)
    }
    val importM3u = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importM3u(uri)
    }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.exportBackup(uri)
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importBackup(uri)
    }
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) ui.pickedCover = uri
    }
    ui.onImportM3u = { importM3u.launch(arrayOf("audio/x-mpegurl", "audio/mpegurl", "application/vnd.apple.mpegurl", "*/*")) }
    ui.onExportM3u = { id, name ->
        exportPlaylistId = id
        exportM3u.launch("$name.m3u")
    }
    ui.onBackup = {
        val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        backup.launch("Sonora-copia-$date.json")
    }
    ui.onRestore = { restore.launch(arrayOf("application/json", "*/*")) }
    ui.onPickCover = { pickCover.launch("image/*") }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val podEpisodes by vm.podcasts.episodes.collectAsState()
    val podStates by vm.podcasts.states.collectAsState()
    // Lo que suena puede ser una canción o un episodio de podcast
    val current = remember(ps.currentId, lib, podEpisodes, podStates) { ps.currentId?.let { vm.trackFor(it) } }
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
                            onNext = { vm.next() },
                            onPrev = { vm.previous() },
                        )
                    }
                    NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
                        val tabs: List<Triple<Screen, ImageVector, String>> = listOf(
                            Triple(Screen.Home, Icons.Rounded.Home, "Inicio"),
                            Triple(Screen.Search, Icons.Rounded.Search, "Buscar"),
                            Triple(Screen.Podcasts, Icons.Rounded.Podcasts, "Podcasts"),
                            Triple(Screen.Library, Icons.Rounded.LibraryMusic, "Tu biblioteca"),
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
                        // Botón "Descargar": abre la web en el navegador del teléfono
                        NavigationBarItem(
                            selected = false,
                            onClick = {
                                try {
                                    context.startActivity(
                                        android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse("https://spodown.com/es/"))
                                    )
                                } catch (_: Exception) {
                                    android.widget.Toast.makeText(context, "No hay navegador para abrir el enlace", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            },
                            icon = { Icon(Icons.Rounded.Download, null) },
                            label = { Text("Descargar", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = Color.Transparent,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            },
        ) { inner ->
            Column(Modifier.fillMaxSize().padding(inner)) {
                if (vm.stack.size == 1) {
                    TopBar(
                        dark = dark,
                        onToggleTheme = { vm.toggleTheme(dark) },
                        onSettings = { vm.navigate(Screen.Settings) },
                    )
                }
                scan?.let { ScanBanner(it) }
                Box(Modifier.weight(1f)) {
                    when (screen) {
                        Screen.Home -> HomeScreen(vm, lib, playlists, ps, onPickFolder)
                        Screen.Search -> SearchScreen(vm, lib, ps, ui)
                        Screen.Library -> LibraryScreen(vm, lib, playlists, ps, ui, onPickFolder)
                        Screen.Wrapped -> WrappedScreen(vm, lib)
                        Screen.Settings -> SettingsScreen(vm, ui, dark, folders, onPickFolder)
                        Screen.Equalizer -> EqualizerScreen(vm)
                        is Screen.Smart -> SmartScreen(vm, lib, screen.kind, ps, ui)
                        is Screen.AlbumDetail -> AlbumDetailScreen(vm, lib, screen.key, ps, ui)
                        is Screen.PlaylistDetail -> PlaylistDetailScreen(vm, lib, screen.id, playlists, ps, ui)
                        is Screen.ArtistDetail -> ArtistDetailScreen(vm, lib, screen.key, ps, ui)
                        Screen.Podcasts -> PodcastsScreen(vm, ui)
                        is Screen.PodcastDetail -> PodcastDetailScreen(vm, screen.feedUrl, ps, ui)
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

    ui.editTrack?.let { t -> EditTagsDialog(vm, ui, t) }

    if (ui.spotifyDialog) {
        SpotifyImportDialog(
            vm = vm,
            onDismiss = { ui.spotifyDialog = false },
            onOpenSettings = {
                ui.spotifyDialog = false
                vm.navigate(Screen.Settings)
            },
        )
    }

    vm.spotifyResult?.let { r ->
        AlertDialog(
            onDismissRequest = { vm.spotifyResult = null },
            title = { Text(if (r.matched > 0) "Playlist importada" else "No encontré canciones") },
            text = {
                Column {
                    Text("“${r.name}”: tienes ${r.matched} de ${r.total} canciones en tu teléfono.")
                    if (r.missing.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text("Te faltan:", fontWeight = FontWeight.SemiBold)
                        Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                            r.missing.forEach { m ->
                                Text("• $m", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (r.playlistId != null) {
                    TextButton(onClick = {
                        vm.spotifyResult = null
                        vm.navigate(Screen.PlaylistDetail(r.playlistId))
                    }) { Text("Abrir playlist") }
                }
            },
            dismissButton = { TextButton(onClick = { vm.spotifyResult = null }) { Text("Cerrar") } },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
    }
}

@Composable
private fun TopBar(dark: Boolean, onToggleTheme: () -> Unit, onSettings: () -> Unit) {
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
        IconButton(onClick = onSettings) { Icon(Icons.Rounded.Settings, "Ajustes") }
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

@Composable
private fun EditTagsDialog(vm: MainViewModel, ui: UiHost, t: Track) {
    var title by remember(t.id) { mutableStateOf(t.title) }
    var artist by remember(t.id) { mutableStateOf(t.artist) }
    var album by remember(t.id) { mutableStateOf(t.album) }
    val picked = ui.pickedCover
    AlertDialog(
        onDismissRequest = { ui.editTrack = null },
        title = { Text("Editar información") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(64.dp).clip(RoundedCornerShape(8.dp))) {
                        if (picked != null) {
                            AsyncImage(model = picked, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            CoverArt(t.cover, t.album, Modifier.fillMaxSize(), 8.dp, 22.sp)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    TextButton(onClick = { ui.onPickCover() }) { Text("Cambiar carátula") }
                }
                OutlinedTextField(title, { title = it }, label = { Text("Título") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
                OutlinedTextField(artist, { artist = it }, label = { Text("Artista (separa con comas)") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                OutlinedTextField(album, { album = it }, label = { Text("Álbum") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                Text(
                    "Los cambios se guardan en Sonora; el archivo original no se modifica.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (vm.hasOverride(t.id)) {
                    TextButton(onClick = {
                        ui.editTrack = null
                        vm.resetTags(t.id)
                    }) { Text("Restaurar información original") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                ui.editTrack = null
                vm.editTags(t.id, title, artist, album, picked)
                ui.pickedCover = null
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = { ui.editTrack = null }) { Text("Cancelar") } },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    )
}

@Composable
private fun SpotifyImportDialog(vm: MainViewModel, onDismiss: () -> Unit, onOpenSettings: () -> Unit) {
    var link by remember { mutableStateOf("") }
    val hasKeys = vm.spotifyId.isNotBlank() && vm.spotifySecret.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Importar de Spotify") },
        text = {
            Column {
                if (!hasKeys) {
                    Text(
                        "Para leer playlists de Spotify necesitas poner tus claves gratis de Spotify en Ajustes → Integraciones (una sola vez).",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        "Pega el enlace de una playlist. Sonora la arma con las canciones que ya tienes y te dice cuáles te faltan.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        link, { link = it },
                        label = { Text("Enlace de la playlist") },
                        placeholder = { Text("https://open.spotify.com/playlist/…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    )
                    if (vm.spotifyBusy) {
                        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Leyendo la playlist…")
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!hasKeys) {
                TextButton(onClick = onOpenSettings) { Text("Ir a Ajustes") }
            } else {
                TextButton(
                    enabled = link.isNotBlank() && !vm.spotifyBusy,
                    onClick = {
                        vm.importSpotify(link)
                        onDismiss()
                    },
                ) { Text("Importar") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    )
}
