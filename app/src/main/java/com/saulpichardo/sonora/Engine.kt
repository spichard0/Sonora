package com.saulpichardo.sonora

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.Player
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Ajustes de sonido compartidos entre la app y el servicio de reproducción
 * (ecualizador, fundido, volumen nivelado y temporizador).
 */
object Engine {

    data class EqInfo(val freqsHz: List<Int>, val minMb: Int, val maxMb: Int)

    val PRESETS = listOf("Plano", "Bajos", "Vocal", "Rock", "Urbano", "Acústico", "Personalizado")

    private var prefs: SharedPreferences? = null

    val eqEnabled = MutableStateFlow(false)
    val eqLevels = MutableStateFlow<List<Int>>(emptyList())   // milibelios por banda
    val eqPreset = MutableStateFlow("Plano")
    val eqInfo = MutableStateFlow<EqInfo?>(null)               // lo rellena el servicio
    val crossfadeSec = MutableStateFlow(0)
    val normalize = MutableStateFlow(false)
    val sleepAt = MutableStateFlow<Long?>(null)
    val sleepEndOfTrack = MutableStateFlow(false)

    /** Reproductor activo (lo usa el widget). Solo se toca desde el hilo principal. */
    @Volatile
    var player: Player? = null

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("engine", Context.MODE_PRIVATE)
        prefs = p
        eqEnabled.value = p.getBoolean("eqOn", false)
        eqLevels.value = (p.getString("eq", "") ?: "").split(',').mapNotNull { it.trim().toIntOrNull() }
        eqPreset.value = p.getString("eqPreset", "Plano") ?: "Plano"
        crossfadeSec.value = p.getInt("xfade", 0)
        normalize.value = p.getBoolean("norm", false)
    }

    private fun save() {
        prefs?.edit()
            ?.putBoolean("eqOn", eqEnabled.value)
            ?.putString("eq", eqLevels.value.joinToString(","))
            ?.putString("eqPreset", eqPreset.value)
            ?.putInt("xfade", crossfadeSec.value)
            ?.putBoolean("norm", normalize.value)
            ?.apply()
    }

    fun setEqEnabled(on: Boolean) {
        eqEnabled.value = on
        save()
    }

    fun setBand(index: Int, levelMb: Int) {
        val info = eqInfo.value ?: return
        val cur = currentLevels(info).toMutableList()
        if (index !in cur.indices) return
        cur[index] = levelMb.coerceIn(info.minMb, info.maxMb)
        eqLevels.value = cur
        eqPreset.value = "Personalizado"
        eqEnabled.value = true
        save()
    }

    fun applyPreset(name: String) {
        val info = eqInfo.value ?: return
        eqPreset.value = name
        if (name != "Personalizado") {
            eqLevels.value = info.freqsHz.map { f -> (presetDb(name, f) * 100).coerceIn(info.minMb, info.maxMb) }
        }
        eqEnabled.value = true
        save()
    }

    fun currentLevels(info: EqInfo): List<Int> =
        if (eqLevels.value.size == info.freqsHz.size) eqLevels.value else List(info.freqsHz.size) { 0 }

    fun setCrossfade(sec: Int) {
        crossfadeSec.value = sec.coerceIn(0, 12)
        save()
    }

    fun setNormalize(on: Boolean) {
        normalize.value = on
        save()
    }

    /** Ganancia (dB) de cada estilo según la frecuencia de la banda. */
    private fun presetDb(name: String, hz: Int): Int = when (name) {
        "Bajos" -> when { hz <= 150 -> 6; hz <= 500 -> 3; else -> 0 }
        "Vocal" -> when { hz < 250 -> -2; hz <= 4000 -> 4; else -> 1 }
        "Rock" -> when { hz <= 250 -> 4; hz <= 2000 -> -1; else -> 4 }
        "Urbano" -> when { hz <= 150 -> 6; hz <= 500 -> 2; hz <= 2000 -> 0; else -> 3 }
        "Acústico" -> when { hz <= 250 -> 2; hz <= 4000 -> 1; else -> 3 }
        else -> 0
    }
}
