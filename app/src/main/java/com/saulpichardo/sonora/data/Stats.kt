package com.saulpichardo.sonora.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Historial y conteo de reproducciones (para Inicio, "Más escuchadas" y "Tu año en Sonora"). */
object Stats {

    data class Data(
        val counts: Map<String, Int> = emptyMap(),
        val last: Map<String, Long> = emptyMap(),
        val history: List<Pair<Long, String>> = emptyList(),
    )

    val data = MutableStateFlow(Data())
    private var file: File? = null
    private const val MAX_HISTORY = 20000

    @Synchronized
    fun init(context: Context) {
        if (file != null) return
        val f = File(context.applicationContext.filesDir, "stats.json")
        file = f
        if (f.exists()) {
            data.value = try { fromJson(JSONObject(f.readText())) } catch (e: Exception) { Data() }
        }
    }

    @Synchronized
    fun record(id: String) {
        val now = System.currentTimeMillis()
        val d = data.value
        data.value = Data(
            counts = d.counts + (id to (d.counts[id] ?: 0) + 1),
            last = d.last + (id to now),
            history = (d.history + (now to id)).takeLast(MAX_HISTORY),
        )
        persist()
    }

    @Synchronized
    fun replace(newData: Data) {
        data.value = newData
        persist()
    }

    /** Cambia ids viejos por nuevos (canciones movidas o renombradas). */
    @Synchronized
    fun remap(ids: Map<String, String>) {
        if (ids.isEmpty()) return
        val d = data.value
        val counts = HashMap<String, Int>()
        d.counts.forEach { (k, v) -> val n = ids[k] ?: k; counts[n] = (counts[n] ?: 0) + v }
        val last = HashMap<String, Long>()
        d.last.forEach { (k, v) -> val n = ids[k] ?: k; last[n] = maxOf(last[n] ?: 0L, v) }
        data.value = Data(counts, last, d.history.map { (t, id) -> t to (ids[id] ?: id) })
        persist()
    }

    // Un solo hilo escribe el archivo, siempre con los datos más recientes,
    // así una escritura vieja nunca pisa a una nueva.
    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val writePending = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun persist() {
        val f = file ?: return
        if (!writePending.compareAndSet(false, true)) return  // ya hay una escritura en cola
        writer.execute {
            writePending.set(false)
            try {
                val text = toJson(data.value).toString()
                val tmp = File(f.path + ".tmp")
                tmp.writeText(text)
                if (!tmp.renameTo(f)) f.writeText(text)
            } catch (_: Exception) {
            }
        }
    }

    fun toJson(d: Data): JSONObject {
        val counts = JSONObject()
        d.counts.forEach { (k, v) -> counts.put(k, v) }
        val last = JSONObject()
        d.last.forEach { (k, v) -> last.put(k, v) }
        val hist = JSONArray()
        d.history.forEach { (t, id) -> hist.put(JSONArray().put(t).put(id)) }
        return JSONObject().put("counts", counts).put("last", last).put("history", hist)
    }

    fun fromJson(o: JSONObject): Data {
        val counts = HashMap<String, Int>()
        o.optJSONObject("counts")?.let { c -> c.keys().forEach { k -> counts[k] = c.optInt(k) } }
        val last = HashMap<String, Long>()
        o.optJSONObject("last")?.let { c -> c.keys().forEach { k -> last[k] = c.optLong(k) } }
        val hist = ArrayList<Pair<Long, String>>()
        o.optJSONArray("history")?.let { h ->
            for (i in 0 until h.length()) {
                val e = h.optJSONArray(i) ?: continue
                hist.add(e.optLong(0) to e.optString(1))
            }
        }
        return Data(counts, last, hist)
    }
}
