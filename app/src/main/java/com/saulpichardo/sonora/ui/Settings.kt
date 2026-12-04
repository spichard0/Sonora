package com.saulpichardo.sonora.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saulpichardo.sonora.Engine
import com.saulpichardo.sonora.MainViewModel
import com.saulpichardo.sonora.Screen
import kotlin.math.roundToInt

@Composable
private fun SettingsGroup(title: String) {
    Text(
        title.uppercase(),
        fontSize = 12.sp,
        letterSpacing = 1.4.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 6.dp),
    )
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp)
            if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) trailing()
    }
}

@Composable
fun BackTitle(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") }
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun SettingsScreen(
    vm: MainViewModel,
    ui: UiHost,
    dark: Boolean,
    folders: List<String>,
    onPickFolder: () -> Unit,
) {
    val crossfade by Engine.crossfadeSec.collectAsState()
    val normalize by Engine.normalize.collectAsState()
    val eqOn by Engine.eqEnabled.collectAsState()
    val eqPreset by Engine.eqPreset.collectAsState()
    val sleepAt by Engine.sleepAt.collectAsState()
    val sleepEnd by Engine.sleepEndOfTrack.collectAsState()
    var spId by remember { mutableStateOf(vm.spotifyId) }
    var spSecret by remember { mutableStateOf(vm.spotifySecret) }
    var jmId by remember { mutableStateOf(vm.jamendoId) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item { BackTitle("Ajustes") { vm.back() } }

        // Apariencia
        item { SettingsGroup("Apariencia") }
        item {
            SettingRow(Icons.Rounded.DarkMode, "Tema oscuro", if (dark) "Activado" else "Desactivado", onClick = { vm.toggleTheme(dark) }) {
                Switch(checked = dark, onCheckedChange = { vm.toggleTheme(dark) })
            }
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text("Ícono de la app", fontSize = 16.sp)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    listOf(
                        Triple("LauncherDefault", Color(0xFF0B0B0D), Color(0xFF3DDC97)),
                        Triple("LauncherPurple", Color(0xFF5B3DF5), Color.White),
                        Triple("LauncherOrange", Color(0xFFFF7A3D), Color.White),
                        Triple("LauncherLight", Color(0xFFF4F4F6), Color(0xFF12A36A)),
                    ).forEach { (name, bg, fg) ->
                        val selected = vm.iconChoice == name
                        Box(
                            Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(bg)
                                .border(
                                    if (selected) 3.dp else 1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    RoundedCornerShape(16.dp),
                                )
                                .clickable { if (!selected) vm.setIcon(name) },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.MusicNote, null, tint = fg) }
                    }
                }
            }
        }

        // Reproducción
        item { SettingsGroup("Reproducción") }
        item {
            SettingRow(
                Icons.Rounded.Equalizer,
                "Ecualizador",
                if (eqOn) "Activado · $eqPreset" else "Desactivado",
                onClick = { vm.navigate(Screen.Equalizer) },
            )
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Fundido entre canciones", fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Text(if (crossfade == 0) "Apagado" else "$crossfade s", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Slider(
                    value = crossfade.toFloat(),
                    onValueChange = { Engine.setCrossfade(it.roundToInt()) },
                    valueRange = 0f..12f,
                    steps = 11,
                )
                Text(
                    "Baja el volumen al final de cada canción y lo sube al empezar la siguiente.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            val supported = Build.VERSION.SDK_INT >= 28
            SettingRow(
                Icons.Rounded.MusicNote,
                "Volumen nivelado",
                if (supported) "Sube las canciones bajitas y controla las muy altas" else "Necesita Android 9 o superior",
                onClick = if (supported) ({ Engine.setNormalize(!normalize) }) else null,
            ) {
                Switch(checked = normalize && supported, enabled = supported, onCheckedChange = { Engine.setNormalize(it) })
            }
        }
        item {
            SettingRow(Icons.Rounded.Speed, "Velocidad de reproducción", "${formatSpeed(vm.speed)}", onClick = { speedMenu(vm, ui) })
        }
        item {
            SettingRow(
                Icons.Rounded.Bedtime,
                "Temporizador para dormir",
                when {
                    sleepEnd -> "Al terminar la canción"
                    sleepAt != null -> "Se detiene a las " + java.text.SimpleDateFormat("h:mm a", java.util.Locale("es")).format(java.util.Date(sleepAt!!))
                    else -> "Apagado"
                },
                onClick = { sleepMenu(vm, ui) },
            )
        }

        // Biblioteca
        item { SettingsGroup("Carpetas de música") }
        if (folders.isEmpty()) {
            item { Text("Todavía no has agregado ninguna carpeta.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
        }
        folders.forEach { f ->
            item(key = f) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(18.dp))
                    Text(folderLabel(f), modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = {
                        ui.confirm = ConfirmSpec("¿Quitar esta carpeta?", "Sus canciones saldrán de la biblioteca. Tus archivos no se borran.", "Quitar") {
                            vm.removeFolder(f)
                        }
                    }) { Icon(Icons.Rounded.Close, "Quitar carpeta", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
        item { SettingRow(Icons.Rounded.CreateNewFolder, "Agregar carpeta", onClick = onPickFolder) }
        item {
            SettingRow(
                Icons.Rounded.Refresh,
                "Actualizar biblioteca",
                "Sonora también busca música nueva cada vez que la abres",
                onClick = { vm.rescan() },
            )
        }

        // Integraciones
        item { SettingsGroup("Integraciones") }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                Text("Spotify (importar playlists)", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Crea una app gratis en developer.spotify.com → Dashboard → Create app (en Redirect URI pon http://127.0.0.1:8888/callback y marca Web API). Copia aquí su Client ID y Client secret.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(spId, { spId = it }, label = { Text("Client ID") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                OutlinedTextField(
                    spSecret, { spSecret = it },
                    label = { Text("Client secret") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
                Button(onClick = { vm.saveSpotifyKeys(spId, spSecret) }, modifier = Modifier.padding(top = 8.dp)) { Text("Guardar claves de Spotify") }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                Text("Jamendo (música gratis)", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Regístrate gratis en devportal.jamendo.com, crea una aplicación y copia aquí su Client ID.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(jmId, { jmId = it }, label = { Text("Client ID de Jamendo") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                Button(onClick = { vm.saveJamendoId(jmId) }, modifier = Modifier.padding(top = 8.dp)) { Text("Guardar") }
            }
        }

        // Copia de seguridad
        item { SettingsGroup("Copia de seguridad") }
        item { SettingRow(Icons.Rounded.Backup, "Guardar copia", "Playlists, favoritas, estadísticas y cambios de información", onClick = { ui.onBackup() }) }
        item { SettingRow(Icons.Rounded.Restore, "Restaurar copia", onClick = { ui.onRestore() }) }

        item {
            Text(
                "Sonora · hecho con Kotlin y Media3",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(24.dp),
            )
        }
    }
}

fun formatSpeed(v: Float): String = if (v == v.toInt().toFloat()) "${v.toInt()}x" else "${v}x"

fun speedMenu(vm: MainViewModel, ui: UiHost) {
    val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
    ui.sheet = SheetSpec(
        title = "Velocidad",
        subtitle = "Actual: ${formatSpeed(vm.speed)}",
        showArt = false,
        options = speeds.map { s ->
            SheetOption(
                if (s == vm.speed) Icons.Rounded.Check else Icons.Rounded.Speed,
                formatSpeed(s) + if (s == 1f) " (normal)" else "",
            ) { vm.applySpeed(s) }
        },
    )
}

fun sleepMenu(vm: MainViewModel, ui: UiHost) {
    val active = Engine.sleepAt.value != null || Engine.sleepEndOfTrack.value
    val opts = mutableListOf<SheetOption>()
    listOf(5, 15, 30, 45, 60, 90).forEach { m -> opts += SheetOption(Icons.Rounded.Bedtime, "$m minutos") { vm.setSleep(m) } }
    opts += SheetOption(Icons.Rounded.MusicNote, "Al terminar la canción") { vm.setSleep(-1) }
    if (active) opts += SheetOption(Icons.Rounded.Close, "Apagar temporizador", danger = true) { vm.setSleep(0) }
    ui.sheet = SheetSpec(title = "Temporizador para dormir", subtitle = if (active) "Activado" else "La música se detendrá sola", showArt = false, options = opts)
}

// ---------- Ecualizador ----------

@Composable
fun EqualizerScreen(vm: MainViewModel) {
    val info by Engine.eqInfo.collectAsState()
    val enabled by Engine.eqEnabled.collectAsState()
    val levels by Engine.eqLevels.collectAsState()
    val preset by Engine.eqPreset.collectAsState()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item { BackTitle("Ecualizador") { vm.back() } }
        val inf = info
        if (inf == null) {
            item {
                Text(
                    "Reproduce una canción para activar el ecualizador.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
            return@LazyColumn
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Activar ecualizador", fontSize = 16.sp, modifier = Modifier.weight(1f))
                Switch(checked = enabled, onCheckedChange = { Engine.setEqEnabled(it) })
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Engine.PRESETS.filter { it != "Personalizado" || preset == "Personalizado" }.forEach { p ->
                    FilterChip(selected = preset == p, onClick = { Engine.applyPreset(p) }, label = { Text(p) }, shape = RoundedCornerShape(50))
                }
            }
        }
        val current = if (levels.size == inf.freqsHz.size) levels else List(inf.freqsHz.size) { 0 }
        inf.freqsHz.forEachIndexed { i, hz ->
            item(key = "band$i") {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                    Row {
                        Text(if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz", modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        val db = current[i] / 100f
                        Text((if (db > 0) "+" else "") + "%.1f dB".format(db), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Slider(
                        value = current[i].toFloat(),
                        onValueChange = { Engine.setBand(i, it.roundToInt()) },
                        valueRange = inf.minMb.toFloat()..inf.maxMb.toFloat(),
                        enabled = enabled,
                    )
                }
            }
        }
        item {
            Box(Modifier.fillMaxWidth().padding(20.dp)) {
                Text(
                    "Los cambios se aplican al momento y se guardan para la próxima vez.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

