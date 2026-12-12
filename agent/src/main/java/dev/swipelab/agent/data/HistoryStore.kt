package dev.swipelab.agent.data

import android.content.Context
import dev.swipelab.agent.engine.Decision
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Un perfil que la IA juzgó: lo que ves en "Historial". */
data class HistoryEntry(
    val name: String,
    val age: Int?,
    val app: String,
    val decision: Decision,
    val reason: String,
    /** Miniatura de la primera foto (JPEG pequeño) o null. */
    val thumb: String?,
    val at: Long,
)

/**
 * Guarda los últimos perfiles juzgados en el almacenamiento privado de la app
 * (nunca sale del teléfono). Se puede borrar desde el panel.
 */
class HistoryStore private constructor(context: Context) {

    private val dir = File(context.filesDir, "history").apply { mkdirs() }
    private val index = File(dir, "history.json")
    private val _entries = MutableStateFlow(load())
    val entries: StateFlow<List<HistoryEntry>> = _entries.asStateFlow()

    fun add(entry: HistoryEntry, thumbJpeg: ByteArray?) {
        val thumb = thumbJpeg?.let { bytes ->
            File(dir, "t${entry.at}.jpg").also { it.writeBytes(bytes) }.absolutePath
        }
        val next = (listOf(entry.copy(thumb = thumb)) + _entries.value).take(MAX)
        _entries.value.drop(MAX - 1).mapNotNull { it.thumb }.forEach { File(it).delete() }
        _entries.value = next
        save(next)
    }

    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
        _entries.value = emptyList()
    }

    private fun save(list: List<HistoryEntry>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(JSONObject().apply {
                put("name", e.name)
                put("age", e.age ?: -1)
                put("app", e.app)
                put("decision", e.decision.name)
                put("reason", e.reason)
                put("thumb", e.thumb ?: "")
                put("at", e.at)
            })
        }
        index.writeText(arr.toString())
    }

    private fun load(): List<HistoryEntry> = try {
        val arr = JSONArray(index.readText())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            HistoryEntry(
                name = o.getString("name"),
                age = o.optInt("age", -1).takeIf { it > 0 },
                app = o.optString("app"),
                decision = Decision.valueOf(o.getString("decision")),
                reason = o.optString("reason"),
                thumb = o.optString("thumb").ifEmpty { null },
                at = o.getLong("at"),
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    companion object {
        private const val MAX = 200

        @Volatile
        private var instance: HistoryStore? = null

        fun get(context: Context): HistoryStore =
            instance ?: synchronized(this) {
                instance ?: HistoryStore(context.applicationContext).also { instance = it }
            }
    }
}
