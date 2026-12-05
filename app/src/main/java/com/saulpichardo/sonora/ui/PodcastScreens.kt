package com.saulpichardo.sonora.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saulpichardo.sonora.DlState
import com.saulpichardo.sonora.MainViewModel
import com.saulpichardo.sonora.PlayerState
import com.saulpichardo.sonora.Screen
import com.saulpichardo.sonora.data.Episode
import com.saulpichardo.sonora.data.EpisodeState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------- Pestaña Podcasts ----------

@Composable
fun PodcastsScreen(vm: MainViewModel, ui: UiHost) {
    val pm = vm.podcasts
    val all by pm.podcasts.collectAsState()
    val subs by pm.subscribed.collectAsState()
    val eps by pm.episodes.collectAsState()
    val states by pm.states.collectAsState()
    val q = vm.podcastQuery

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                PageHeader("Podcasts", if (subs.isEmpty()) null else "${subs.size}") {
                    PillButton(Icons.Rounded.Refresh, if (pm.refreshing) "Actualizando…" else "Actualizar") { pm.refreshAll() }
                    PillButton(Icons.Rounded.Link, "Pegar enlace RSS") {
                        ui.nameDialog = NameDialogSpec("Enlace RSS del podcast", "", "Suscribirme") { pm.subscribeUrl(it) }
                    }
                }
                TextField(
                    value = q,
                    onValueChange = {
                        vm.podcastQuery = it
                        if (it.isBlank()) pm.search("")
                    },
                    placeholder = { Text("Busca un podcast por nombre") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = {
                        if (q.isNotEmpty()) {
                            IconButton(onClick = {
                                vm.podcastQuery = ""
                                pm.search("")
                            }) { Icon(Icons.Rounded.Close, "Borrar") }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { pm.search(q) }),
                    shape = RoundedCornerShape(12.dp),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
                )
            }
        }

        // Resultados de búsqueda
        if (q.isNotBlank()) {
            if (pm.searching) {
                item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
            }
            pm.searchError?.let { err ->
                item { Text(err, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }
            if (!pm.searching && pm.searchResults.isEmpty() && pm.searchError == null) {
                item {
                    Text(
                        "Pulsa buscar en el teclado para encontrar podcasts.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
            items(pm.searchResults, key = { "s_" + it.feedUrl }) { r ->
                val isSub = r.feedUrl in subs
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            pm.open(r.feedUrl, r)
                            vm.navigate(Screen.PodcastDetail(r.feedUrl))
                        }
                        .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CoverArt(r.image, r.title, Modifier.size(56.dp), 8.dp, 20.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(r.author, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (isSub) {
                        Icon(Icons.Rounded.Check, "Suscrito", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(12.dp))
                    } else {
                        TextButton(onClick = {
                            pm.open(r.feedUrl, r)
                            pm.subscribe(r.feedUrl)
                        }) { Text("Suscribirme") }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }

        // Suscripciones
        if (subs.isNotEmpty()) {
            item { SectionTitle("Tus podcasts") }
        } else if (q.isBlank()) {
            item {
                Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.Podcasts, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    Text("Aún no sigues ningún podcast", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Búscalo por nombre arriba o pega el enlace RSS de cualquier podcast.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(subs, key = { "p_$it" }) { feed ->
            val p = all[feed]
            val newCount = remember(eps, states, p) { pm.newCount(feed) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { vm.navigate(Screen.PodcastDetail(feed)) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverArt(p?.image, p?.title ?: "P", Modifier.size(64.dp), 8.dp, 22.sp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(p?.title ?: feed, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (!p?.author.isNullOrEmpty()) {
                        Text(p?.author ?: "", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (newCount > 0) {
                        Text(
                            if (newCount == 1) "1 episodio nuevo" else "$newCount episodios nuevos",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

// ---------- Un podcast y sus episodios ----------

@Composable
fun PodcastDetailScreen(vm: MainViewModel, feedUrl: String, ps: PlayerState, ui: UiHost) {
    val pm = vm.podcasts
    val all by pm.podcasts.collectAsState()
    val subs by pm.subscribed.collectAsState()
    val eps by pm.episodes.collectAsState()
    val states by pm.states.collectAsState()
    val p = all[feedUrl]
    val list = eps[feedUrl].orEmpty()
    val isSub = feedUrl in subs
    var showAllDesc by remember { mutableStateOf(false) }

    LaunchedEffect(feedUrl) {
        pm.open(feedUrl)
        pm.markOpened(feedUrl)
    }

    val firstUnplayed = list.firstOrNull { states[it.key]?.played != true }
    val onPlay: (() -> Unit)? = if (firstUnplayed != null) {
        { vm.playEpisode(firstUnplayed.key) }
    } else {
        null
    }
    val onMore: (() -> Unit)? = if (isSub) {
        {
            ui.sheet = SheetSpec(
                title = p?.title ?: "Podcast",
                subtitle = p?.author,
                cover = p?.image,
                options = listOf(
                    SheetOption(Icons.Rounded.Refresh, "Buscar episodios nuevos") { pm.open(feedUrl, force = true) },
                    SheetOption(Icons.Rounded.Close, "Cancelar suscripción", danger = true) {
                        ui.confirm = ConfirmSpec(
                            "Cancelar suscripción",
                            "Dejarás de seguir este podcast y se borrarán sus episodios descargados.",
                            "Cancelar suscripción",
                        ) { pm.unsubscribe(feedUrl) }
                    },
                ),
            )
        }
    } else {
        null
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            DetailHeader(
                seed = p?.title ?: "Podcast",
                cover = p?.image,
                eyebrow = "Podcast",
                title = p?.title ?: "Cargando…",
                subtitle = listOfNotNull(
                    p?.author?.ifEmpty { null },
                    if (list.isNotEmpty()) "${list.size} episodios" else null,
                ).joinToString(" · "),
                onBack = { vm.back() },
                onMore = onMore,
                onPlay = onPlay,
                onShuffle = null,
                art = { m -> CoverArt(p?.image, p?.title ?: "P", m, 12.dp, 72.sp) },
            )
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                PillButton(
                    if (isSub) Icons.Rounded.Check else Icons.Rounded.Add,
                    if (isSub) "Suscrito" else "Suscribirme",
                    accent = !isSub,
                ) {
                    if (isSub) onMore?.invoke() else pm.subscribe(feedUrl)
                }
                val desc = p?.description.orEmpty()
                if (desc.isNotEmpty()) {
                    Text(
                        desc,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                        maxLines = if (showAllDesc) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 12.dp).clickable { showAllDesc = !showAllDesc },
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        if (pm.loadingFeeds[feedUrl] == true && list.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
        }
        pm.feedErrors[feedUrl]?.let { err ->
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(err, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { pm.open(feedUrl, force = true) }) { Text("Reintentar") }
                }
            }
        }
        items(list, key = { it.key }) { e ->
            EpisodeRow(
                vm = vm,
                ui = ui,
                e = e,
                st = states[e.key],
                playing = ps.currentId == e.key,
                dl = pm.downloads[e.key],
            )
        }
    }
}

private val dateFmt = SimpleDateFormat("d MMM yyyy", Locale("es"))

@Composable
private fun EpisodeRow(
    vm: MainViewModel,
    ui: UiHost,
    e: Episode,
    st: EpisodeState?,
    playing: Boolean,
    dl: DlState?,
) {
    val pm = vm.podcasts
    val played = st?.played == true
    val downloaded = st?.file != null && pm.isDownloaded(e.key)
    val status = when {
        played -> "Escuchado"
        (st?.positionMs ?: 0L) > 0L && e.durationMs > 0 -> "Quedan " + fmtLong(e.durationMs - (st?.positionMs ?: 0L))
        (st?.positionMs ?: 0L) > 0L -> "Empezado"
        e.durationMs > 0 -> fmtLong(e.durationMs)
        else -> ""
    }
    val faded = if (played) 0.55f else 1f

    Column(
        Modifier
            .fillMaxWidth()
            .clickable { vm.playEpisode(e.key) }
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 4.dp),
    ) {
        if (e.published > 0) {
            Text(
                dateFmt.format(Date(e.published)),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = faded),
            )
        }
        Text(
            e.title,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = (if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground).copy(alpha = faded),
            modifier = Modifier.padding(end = 12.dp),
        )
        if (e.description.isNotEmpty()) {
            Text(
                e.description,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = faded),
                modifier = Modifier.padding(top = 2.dp, end = 12.dp),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(status, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            when {
                dl == DlState.Downloading -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
                downloaded -> IconButton(onClick = {
                    ui.confirm = ConfirmSpec("Borrar descarga", "El episodio seguirá disponible para escucharlo por internet.", "Borrar") {
                        pm.deleteDownload(e.key)
                    }
                }) { Icon(Icons.Rounded.DownloadDone, "Descargado", tint = MaterialTheme.colorScheme.primary) }
                else -> IconButton(onClick = { pm.download(e.key) }) {
                    Icon(Icons.Rounded.Download, "Descargar", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            IconButton(onClick = {
                val options = mutableListOf(
                    SheetOption(Icons.Rounded.QueueMusic, "Reproducir a continuación") { vm.queueEpisode(e.key) },
                    if (played) {
                        SheetOption(Icons.Rounded.RadioButtonUnchecked, "Marcar como no escuchado") { pm.setPlayed(e.key, false) }
                    } else {
                        SheetOption(Icons.Rounded.CheckCircle, "Marcar como escuchado") { pm.setPlayed(e.key, true) }
                    },
                )
                if (downloaded) {
                    options += SheetOption(Icons.Rounded.Delete, "Borrar descarga", danger = true) { pm.deleteDownload(e.key) }
                }
                ui.sheet = SheetSpec(
                    title = e.title,
                    subtitle = vm.podcasts.podcasts.value[e.feedUrl]?.title,
                    cover = e.image ?: vm.podcasts.podcasts.value[e.feedUrl]?.image,
                    options = options,
                )
            }) { Icon(Icons.Rounded.MoreVert, "Más opciones", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
