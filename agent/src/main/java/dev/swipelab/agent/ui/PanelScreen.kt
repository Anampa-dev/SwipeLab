@file:OptIn(ExperimentalMaterial3Api::class)

package dev.swipelab.agent.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import dev.swipelab.agent.ai.LocalModel
import dev.swipelab.agent.ai.ModelStatus
import dev.swipelab.agent.data.HistoryEntry
import dev.swipelab.agent.data.HistoryStore
import dev.swipelab.agent.data.SettingsRepository
import dev.swipelab.agent.engine.Decision
import dev.swipelab.agent.model.AgentSettings
import dev.swipelab.agent.model.AppMode
import dev.swipelab.agent.model.TargetApps
import java.text.DateFormat
import java.util.Date
import dev.swipelab.agent.service.AgentState
import dev.swipelab.agent.service.LiveSnapshot
import dev.swipelab.agent.service.SwipeAgentService
import kotlin.math.roundToInt

@Composable
fun PanelScreen(repo: SettingsRepository, history: HistoryStore) {
    val f by repo.settings.collectAsStateWithLifecycle()
    val model by LocalModel.status.collectAsStateWithLifecycle()
    val entries by history.entries.collectAsStateWithLifecycle()
    val connected by AgentState.connected.collectAsStateWithLifecycle()
    val last by AgentState.last.collectAsStateWithLifecycle()
    val stats by AgentState.stats.collectAsStateWithLifecycle()
    val paused by AgentState.paused.collectAsStateWithLifecycle()
    val notice by AgentState.notice.collectAsStateWithLifecycle()
    val ctx = LocalContext.current

    var serviceEnabled by remember { mutableStateOf(isServiceEnabled(ctx)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        serviceEnabled = isServiceEnabled(ctx)
        LocalModel.refresh(ctx)
    }

    Surface(color = Bg, contentColor = MaterialTheme.colorScheme.onSurface) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Header()

        StatusSection(
            serviceOn = serviceEnabled || connected,
            agentEnabled = f.agentEnabled,
            onAgentEnabled = { on -> repo.update { it.copy(agentEnabled = on) } },
            onOpenSettings = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
            onOpenDemo = { openApp(ctx, TargetApps.DEMO_PKG) },
            paused = paused,
            onPaused = { AgentState.setPaused(it) },
            notice = notice,
            evaluated = stats.evaluated,
            autoLikes = stats.autoLikes,
            autoNopes = stats.autoNopes,
            maxActions = f.maxActions,
            lastMethod = stats.lastMethod,
        )

        DescriptionSection(f, repo)
        AiSection(model)
        AppsSection(f, repo)
        BehaviourSection(f, repo)
        HistorySection(entries, onClear = { history.clear() })
        DiagnosticsSection(last)

        TextButton(onClick = { AgentState.resetStats() }) {
            Text("Reiniciar contador de la sesión", color = Muted)
        }
        Spacer(Modifier.height(24.dp))
    }
    }
}

@Composable
private fun Header() {
    Column {
        Text("SwipeLab Agent", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(
            "Escribe lo que buscas. Una IA dentro de tu teléfono mira las fotos y el texto de cada perfil y da ❤ o ✗ por ti.",
            fontSize = 14.sp,
            color = Muted,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun StatusSection(
    serviceOn: Boolean,
    agentEnabled: Boolean,
    onAgentEnabled: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDemo: () -> Unit,
    paused: Boolean,
    onPaused: (Boolean) -> Unit,
    notice: String?,
    evaluated: Int,
    autoLikes: Int,
    autoNopes: Int,
    maxActions: Int,
    lastMethod: String?,
) {
    Section(
        title = if (serviceOn) "● Servicio activo" else "○ Servicio desactivado",
        subtitle = if (serviceOn) {
            "Abre una app de citas y verás la tarjeta arriba. En modo Automático aparece un botón ⏸ a la derecha para pausar."
        } else {
            "Actívalo en Ajustes › Accesibilidad › SwipeLab Agent. Si aparece en gris, ve a Información de la app › ⋮ › Permitir ajustes restringidos."
        },
    ) {
        if (!serviceOn) {
            Button(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
                Text("Abrir ajustes de accesibilidad")
            }
        }
        SwitchRow("Agente encendido", "Apágalo sin desactivar el servicio", agentEnabled, onAgentEnabled)
        SwitchRow("Pausar automático", "También con el botón ⏸ flotante", paused, onPaused)
        if (notice != null) {
            Text("⚠ $notice", color = Warn, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        val limit = if (maxActions > 0) " de $maxActions" else ""
        Text(
            "Esta sesión: $evaluated perfiles juzgados · ❤ $autoLikes · ✗ $autoNopes (${autoLikes + autoNopes}$limit acciones)",
            fontSize = 13.sp,
            color = Muted,
        )
        if (lastMethod != null) {
            Text("Última acción por: $lastMethod", fontSize = 12.sp, color = Muted)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onOpenDemo, modifier = Modifier.fillMaxWidth()) {
            Text("Probar con la app demo")
        }
    }
}

@Composable
private fun DescriptionSection(f: AgentSettings, repo: SettingsRepository) {
    Section(
        "Lo que buscas",
        "Escríbelo como se lo dirías a un amigo. La IA lo usa para juzgar fotos y texto de cada perfil.",
    ) {
        var text by remember { mutableStateOf(f.description) }
        OutlinedTextField(
            value = text,
            onValueChange = { v -> text = v; repo.update { it.copy(description = v) } },
            placeholder = {
                Text(
                    "Ej.: mujer de 22 a 32 años, estilo natural, que no fume ni salga con cigarro en las fotos, " +
                        "que no busque nada serio, sin hijos. Nada de perfiles solo con fotos en grupo.",
                    color = Muted,
                )
            },
            minLines = 4,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "Cuanto más concreto, mejor. Si cambias el texto, la IA vuelve a juzgar los perfiles.",
            fontSize = 12.sp,
            color = Muted,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun AiSection(status: ModelStatus) {
    val ctx = LocalContext.current
    Section(
        "IA en el teléfono",
        "Gemma 4 E2B de Google (gratis, licencia abierta). Corre sin internet: las fotos nunca salen del teléfono. " +
            "Pesa 2,6 GB y necesita un teléfono con 6 GB de RAM o más.",
    ) {
        when (status) {
            ModelStatus.Missing, is ModelStatus.Failed -> {
                if (status is ModelStatus.Failed) {
                    Text("⚠ ${status.message}", color = Warn, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
                }
                Text("Aún no está descargada.", fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { LocalModel.download(ctx, allowMobileData = false) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Descargar con Wi-Fi (2,6 GB)")
                }
                TextButton(onClick = { LocalModel.download(ctx, allowMobileData = true) }) {
                    Text("Descargar también con datos móviles", color = Muted)
                }
            }
            is ModelStatus.Downloading -> {
                Text(
                    "Descargando… ${(status.fraction * 100).toInt()}% " +
                        "(${status.downloaded / 1_000_000} de ${status.total / 1_000_000} MB)",
                    fontSize = 14.sp,
                )
                LinearProgressIndicator(
                    progress = { status.fraction },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
                TextButton(onClick = { LocalModel.cancelDownload(ctx) }) { Text("Cancelar", color = Muted) }
            }
            ModelStatus.Ready -> ModelReady("Lista ✓ — se carga en memoria al primer perfil.")
            ModelStatus.Loading -> ModelReady("Cargando en memoria… (unos segundos)")
            is ModelStatus.Loaded -> ModelReady("Funcionando ✓ (usa la ${status.backend})")
        }
    }
}

@Composable
private fun ModelReady(text: String) {
    val ctx = LocalContext.current
    Text(text, fontSize = 14.sp, color = Good)
    var confirm by remember { mutableStateOf(false) }
    TextButton(onClick = { if (confirm) LocalModel.delete(ctx) else confirm = true }) {
        Text(if (confirm) "Toca otra vez para borrarla (2,6 GB)" else "Borrar la IA del teléfono", color = Muted)
    }
}

@Composable
private fun BehaviourSection(f: AgentSettings, repo: SettingsRepository) {
    Section("Cómo trabaja") {
        FieldLabel("Fotos que mira por perfil", "${f.photosPerProfile}")
        Slider(
            value = f.photosPerProfile.toFloat(),
            onValueChange = { v -> repo.update { it.copy(photosPerProfile = v.roundToInt()) } },
            valueRange = 1f..AgentSettings.MAX_PHOTOS.toFloat(),
            steps = AgentSettings.MAX_PHOTOS - 2,
        )
        Text(
            "Más fotos = mejor criterio pero más lento. En modo Asistente mira solo la foto visible.",
            fontSize = 12.sp,
            color = Muted,
        )

        FieldLabel("Espera antes de cada toque", "${"%.1f".format(f.actionDelayMs / 1000f)} s")
        Slider(
            value = f.actionDelayMs.toFloat(),
            onValueChange = { v -> repo.update { it.copy(actionDelayMs = (v / 100).roundToInt() * 100) } },
            valueRange = 500f..6000f,
        )

        FieldLabel("Parar después de", if (f.maxActions == 0) "sin límite" else "${f.maxActions} acciones")
        Slider(
            value = f.maxActions.toFloat(),
            onValueChange = { v -> repo.update { it.copy(maxActions = (v / 10).roundToInt() * 10) } },
            valueRange = 0f..500f,
        )
        Text(
            "Para que trabaje solo: deja la app de citas abierta y el teléfono enchufado. " +
                "La pantalla no se apaga mientras el agente está activo. No puede trabajar si usas otra app.",
            fontSize = 12.sp,
            color = Muted,
        )
    }
}

@Composable
private fun HistorySection(entries: List<HistoryEntry>, onClear: () -> Unit) {
    val likes = entries.count { it.decision == Decision.LIKE }
    Section(
        "Historial",
        if (entries.isEmpty()) "Aquí verás a quién le dio ❤ o ✗ y por qué." else "${entries.size} perfiles · ❤ $likes · ✗ ${entries.size - likes}",
    ) {
        var onlyLikes by remember { mutableStateOf(false) }
        if (entries.isNotEmpty()) {
            SwitchRow("Solo los ❤", checked = onlyLikes) { onlyLikes = it }
        }
        val shown = entries.filter { !onlyLikes || it.decision == Decision.LIKE }.take(50)
        shown.forEachIndexed { i, e ->
            if (i > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp))
            HistoryRow(e)
        }
        if (entries.isNotEmpty()) {
            TextButton(onClick = onClear) { Text("Borrar historial", color = Muted) }
        }
    }
}

@Composable
private fun HistoryRow(e: HistoryEntry) {
    val bitmap = remember(e.thumb) { e.thumb?.let { BitmapFactory.decodeFile(it) }?.asImageBitmap() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)),
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Row {
                Text(
                    if (e.decision == Decision.LIKE) "❤" else "✗",
                    color = if (e.decision == Decision.LIKE) Good else Bad,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(6.dp))
                Text("${e.name}${e.age?.let { ", $it" } ?: ""}", fontWeight = FontWeight.Medium)
            }
            Text(e.reason, fontSize = 13.sp, color = Muted)
            Text(
                "${e.app} · ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(e.at))}",
                fontSize = 11.sp,
                color = Muted,
            )
        }
    }
}

@Composable
private fun AppsSection(f: AgentSettings, repo: SettingsRepository) {
    val ctx = LocalContext.current
    Section(
        "Apps y modo",
        "Asistente: te muestra la recomendación y tocas tú. Automático: toca ❤ o ✗ por ti. " +
            "Ojo: las apps de citas prohíben la automatización en sus términos y pueden suspender tu cuenta.",
    ) {
        TargetApps.all.forEachIndexed { i, app ->
            if (i > 0) HorizontalDivider(Modifier.padding(vertical = 10.dp))
            val installed = remember(app.pkg) { isInstalled(ctx, app.pkg) }
            val mode = f.modeFor(app.pkg)
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                Text(app.label, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                if (!installed) Text("no instalada", fontSize = 12.sp, color = Muted)
            }
            SingleChips(AppMode.entries, mode, { it.label }) { m ->
                repo.update { it.copy(appModes = it.appModes + (app.pkg to m)) }
            }
            if (mode == AppMode.AUTO && app.pkg != TargetApps.DEMO_PKG) {
                val calibrated = f.taps[app.pkg] != null
                Text(
                    if (calibrated) {
                        "Botones calibrados ✓"
                    } else {
                        "Sin calibrar: buscará los botones por su nombre y, si no los encuentra, deslizará la tarjeta. Calibrar es lo más fiable."
                    },
                    fontSize = 12.sp,
                    color = if (calibrated) Good else Muted,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Row {
                    TextButton(
                        enabled = installed,
                        onClick = {
                            AgentState.requestCalibration(app.pkg)
                            openApp(ctx, app.pkg)
                        },
                    ) { Text(if (calibrated) "Volver a calibrar" else "Calibrar botones") }
                    if (calibrated) {
                        TextButton(onClick = { repo.update { it.copy(taps = it.taps - app.pkg) } }) {
                            Text("Borrar", color = Muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticsSection(last: LiveSnapshot?) {
    Section("Último perfil", "Lo que leyó el agente en pantalla y lo que respondió la IA.") {
        if (last == null) {
            Text("Todavía nada. Abre la demo o una app de citas.", color = Muted, fontSize = 14.sp)
            return@Section
        }
        val p = last.profile
        Text("${last.appLabel} · ${p.name ?: "?"}, ${p.age ?: "?"}", fontWeight = FontWeight.Medium)
        val j = last.judgment
        if (j == null) {
            Text("La IA está mirando este perfil…", color = Muted, modifier = Modifier.padding(top = 4.dp))
        } else {
            val color = when (j.decision) {
                Decision.LIKE -> Good
                Decision.NOPE -> Bad
                Decision.REVIEW -> Warn
            }
            Text(j.decision.label, color = color, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
            Text(j.reason, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(6.dp))
        var showRaw by remember { mutableStateOf(false) }
        TextButton(onClick = { showRaw = !showRaw }) {
            Text(if (showRaw) "Ocultar texto leído" else "Ver texto leído (${last.lines.size} líneas)")
        }
        if (showRaw) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0B0A10), RoundedCornerShape(12.dp))
                    .padding(10.dp),
            ) {
                last.lines.take(80).forEach {
                    Text(it, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Muted)
                }
            }
        }
    }
}

private fun isServiceEnabled(ctx: Context): Boolean {
    val enabled = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        ?: return false
    val component = ComponentName(ctx, SwipeAgentService::class.java)
    val names = setOf(component.flattenToString(), component.flattenToShortString())
    return enabled.split(':').any { entry -> names.any { it.equals(entry, ignoreCase = true) } }
}

private fun isInstalled(ctx: Context, pkg: String): Boolean =
    ctx.packageManager.getLaunchIntentForPackage(pkg) != null

private fun openApp(ctx: Context, pkg: String) {
    val intent = ctx.packageManager.getLaunchIntentForPackage(pkg)
    if (intent != null) {
        ctx.startActivity(intent)
    } else {
        AgentState.finishCalibration()
        Toast.makeText(ctx, "${TargetApps.label(pkg)} no está instalada", Toast.LENGTH_SHORT).show()
    }
}
