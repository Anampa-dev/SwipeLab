package dev.swipelab.agent.ai

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import dev.swipelab.agent.engine.JudgePrompt
import dev.swipelab.agent.engine.Judgment
import dev.swipelab.agent.model.AgentSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface ModelStatus {
    data object Missing : ModelStatus
    data class Downloading(val downloaded: Long, val total: Long) : ModelStatus {
        val fraction: Float get() = if (total > 0) downloaded.toFloat() / total else 0f
    }
    /** El archivo está en el teléfono pero la IA aún no se cargó en memoria. */
    data object Ready : ModelStatus
    data object Loading : ModelStatus
    data class Loaded(val backend: String) : ModelStatus
    data class Failed(val message: String) : ModelStatus
}

/**
 * La IA que corre dentro del teléfono: Gemma 4 E2B (Google, licencia Apache 2.0) con LiteRT-LM.
 * Entiende imágenes y texto. Nada sale del teléfono: solo se usa internet una vez,
 * para descargar el modelo.
 */
object LocalModel {
    const val FILE_NAME = "gemma-4-E2B-it.litertlm"
    const val SIZE_BYTES = 2_588_147_712L
    const val SOURCE = "huggingface.co/litert-community/gemma-4-E2B-it-litert-lm"
    private const val URL =
        "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/$FILE_NAME"
    private const val TAG = "SwipeLab"
    private const val PREFS = "swipelab_model"
    private const val KEY_DOWNLOAD = "download_id"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** La IA atiende un perfil a la vez. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val worker = Dispatchers.IO.limitedParallelism(1)

    private val _status = MutableStateFlow<ModelStatus>(ModelStatus.Missing)
    val status: StateFlow<ModelStatus> = _status.asStateFlow()

    private var engine: Engine? = null
    private var progressJob: Job? = null

    fun file(context: Context): File =
        File(context.getExternalFilesDir(null), "models/$FILE_NAME")

    /**
     * El archivo está completo. Ojo: el gestor de descargas reserva el tamaño final
     * desde el principio, así que el tamaño solo vale si no hay una descarga en curso.
     */
    fun isOnDisk(context: Context): Boolean =
        prefs(context.applicationContext).getLong(KEY_DOWNLOAD, -1L) < 0 && file(context).length() == SIZE_BYTES

    /** Revisa el disco y una descarga en curso. Llamar al abrir el panel. */
    fun refresh(context: Context) {
        val ctx = context.applicationContext
        if (engine != null) return
        val id = prefs(ctx).getLong(KEY_DOWNLOAD, -1L)
        when {
            id >= 0 && queryDownload(ctx, id) != null -> watchDownload(ctx, id)
            isOnDisk(ctx) -> _status.value = ModelStatus.Ready
            _status.value !is ModelStatus.Failed -> _status.value = ModelStatus.Missing
        }
    }

    fun download(context: Context, allowMobileData: Boolean) {
        val ctx = context.applicationContext
        val target = file(ctx)
        target.parentFile?.mkdirs()
        target.delete()
        val request = DownloadManager.Request(Uri.parse(URL))
            .setTitle("IA de SwipeLab (Gemma 4, 2,6 GB)")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationUri(Uri.fromFile(target))
            .setAllowedOverMetered(allowMobileData)
            .setAllowedOverRoaming(false)
        val id = dm(ctx).enqueue(request)
        prefs(ctx).edit().putLong(KEY_DOWNLOAD, id).apply()
        watchDownload(ctx, id)
    }

    fun cancelDownload(context: Context) {
        val ctx = context.applicationContext
        val id = prefs(ctx).getLong(KEY_DOWNLOAD, -1L)
        if (id >= 0) dm(ctx).remove(id)
        prefs(ctx).edit().remove(KEY_DOWNLOAD).apply()
        progressJob?.cancel()
        file(ctx).delete()
        _status.value = ModelStatus.Missing
    }

    fun delete(context: Context) {
        val f = file(context)
        scope.launch(worker) {
            engine?.close()
            engine = null
            f.delete()
            _status.value = ModelStatus.Missing
        }
    }

    private fun watchDownload(ctx: Context, id: Long) {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val q = queryDownload(ctx, id)
                if (q == null) {
                    prefs(ctx).edit().remove(KEY_DOWNLOAD).apply()
                    _status.value = ModelStatus.Failed("La descarga se canceló.")
                    return@launch
                }
                val (state, done, total) = q
                when (state) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        prefs(ctx).edit().remove(KEY_DOWNLOAD).apply()
                        _status.value = if (file(ctx).length() == SIZE_BYTES) ModelStatus.Ready
                        else ModelStatus.Failed("El archivo descargado está incompleto. Vuelve a intentarlo.")
                        return@launch
                    }
                    DownloadManager.STATUS_FAILED -> {
                        prefs(ctx).edit().remove(KEY_DOWNLOAD).apply()
                        _status.value = ModelStatus.Failed("La descarga falló. Revisa tu conexión y el espacio libre.")
                        return@launch
                    }
                    else -> _status.value = ModelStatus.Downloading(done, if (total > 0) total else SIZE_BYTES)
                }
                delay(1000)
            }
        }
    }

    /** @return (estado, bytes descargados, total) o null si la descarga ya no existe. */
    private fun queryDownload(ctx: Context, id: Long): Triple<Int, Long, Long>? =
        dm(ctx).query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (!c.moveToFirst()) return null
            Triple(
                c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
            )
        }

    private fun dm(ctx: Context) = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ------------------------------------------------------------------ inferencia

    /**
     * Mira las capturas (JPEG) y el texto del perfil y decide.
     * La primera vez carga la IA en memoria (unos segundos).
     */
    suspend fun judge(context: Context, photos: List<ByteArray>, description: String, profileText: String): Judgment =
        withContext(worker) {
            val e = ensureEngine(context.applicationContext)
            val contents = photos.map { Content.ImageBytes(it) } +
                Content.Text(JudgePrompt.user(description, profileText, photos.size))
            val started = System.currentTimeMillis()
            val answer = e.createConversation(ConversationConfig(Contents.of(JudgePrompt.system))).use { c ->
                c.sendMessage(Contents.of(contents)).contents.contents
                    .filterIsInstance<Content.Text>()
                    .joinToString("") { it.text }
            }
            Log.d(TAG, "IA ${System.currentTimeMillis() - started} ms: ${answer.replace('\n', ' ')}")
            JudgePrompt.parse(answer)
        }

    private fun ensureEngine(ctx: Context): Engine {
        engine?.let { return it }
        val path = file(ctx)
        check(isOnDisk(ctx)) { "Falta descargar la IA" }
        _status.value = ModelStatus.Loading
        // Primero la GPU (mucho más rápida); si el teléfono no la soporta, el procesador.
        val attempts = listOf<Pair<String, () -> Backend>>("GPU" to { Backend.GPU() }, "CPU" to { Backend.CPU() })
        var lastError: Throwable? = null
        for ((name, backend) in attempts) {
            try {
                val e = Engine(
                    EngineConfig(
                        modelPath = path.absolutePath,
                        backend = backend(),
                        visionBackend = backend(),
                        maxNumImages = AgentSettings.MAX_PHOTOS,
                        cacheDir = ctx.cacheDir.absolutePath,
                    ),
                )
                e.initialize()
                engine = e
                _status.value = ModelStatus.Loaded(name)
                Log.d(TAG, "IA cargada en $name")
                return e
            } catch (t: Throwable) {
                Log.w(TAG, "IA no cargó en $name", t)
                lastError = t
            }
        }
        _status.value = ModelStatus.Failed("No se pudo cargar la IA: ${lastError?.message ?: "error desconocido"}")
        throw IllegalStateException("No se pudo cargar la IA", lastError)
    }

    /** Libera la memoria (≈1–2 GB) cuando el agente se apaga. */
    fun release() {
        scope.launch(worker) { // en el mismo hilo que la inferencia: nunca se cierra a mitad de un perfil
            engine?.close()
            engine = null
            if (_status.value is ModelStatus.Loaded) _status.value = ModelStatus.Ready
        }
    }
}
