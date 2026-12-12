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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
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
import dev.swipelab.agent.data.FilterRepository
import dev.swipelab.agent.engine.Decision
import dev.swipelab.agent.model.AppMode
import dev.swipelab.agent.model.Filters
import dev.swipelab.agent.model.Gender
import dev.swipelab.agent.model.KidsPref
import dev.swipelab.agent.model.LookingFor
import dev.swipelab.agent.model.SmokingPref
import dev.swipelab.agent.model.TargetApps
import dev.swipelab.agent.model.UnknownPolicy
import dev.swipelab.agent.model.parseList
import dev.swipelab.agent.service.AgentState
import dev.swipelab.agent.service.LiveSnapshot
import dev.swipelab.agent.service.SwipeAgentService
import kotlin.math.roundToInt

@Composable
fun PanelScreen(repo: FilterRepository) {
    val f by repo.filters.collectAsStateWithLifecycle()
    val connected by AgentState.connected.collectAsStateWithLifecycle()
    val last by AgentState.last.collectAsStateWithLifecycle()
    val stats by AgentState.stats.collectAsStateWithLifecycle()
    val paused by AgentState.paused.collectAsStateWithLifecycle()
    val notice by AgentState.notice.collectAsStateWithLifecycle()
    val ctx = LocalContext.current

    var serviceEnabled by remember { mutableStateOf(isServiceEnabled(ctx)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { serviceEnabled = isServiceEnabled(ctx) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Bg)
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

        AppsSection(f, repo)
        WhoSection(f, repo)
        LifestyleSection(f, repo)
        KeywordsSection(f, repo)
        BehaviourSection(f, repo)
        DiagnosticsSection(last)

        TextButton(onClick = { repo.reset(); AgentState.resetStats() }) {
            Text("Restablecer filtros", color = Muted)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Header() {
    Column {
        Text("SwipeLab Agent", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(
            "Configura lo que buscas. El agente lee cada perfil, lo compara con tus filtros y te dice por qué sí o por qué no.",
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
            "Esta sesión: $evaluated perfiles leídos · ❤ $autoLikes · ✗ $autoNopes (${autoLikes + autoNopes}$limit acciones)",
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
private fun WhoSection(f: Filters, repo: FilterRepository) {
    Section("A quién buscas", "Lo que no marques cuenta como \"cualquiera\".") {
        FieldLabel("Género")
        MultiChips(Gender.entries, f.genders, { it.label }) { set -> repo.update { it.copy(genders = set) } }

        FieldLabel("Edad", "${f.ageMin} – ${f.ageMaxLabel}")
        RangeSlider(
            value = f.ageMin.toFloat()..f.ageMax.toFloat(),
            onValueChange = { r ->
                repo.update { it.copy(ageMin = r.start.roundToInt(), ageMax = r.endInclusive.roundToInt()) }
            },
            valueRange = Filters.AGE_FLOOR.toFloat()..Filters.AGE_CEIL.toFloat(),
            steps = Filters.AGE_CEIL - Filters.AGE_FLOOR - 1,
        )

        SwitchRow(
            title = "Limitar distancia",
            subtitle = f.maxDistanceKm?.let { "Hasta $it km" } ?: "Sin límite",
            checked = f.maxDistanceKm != null,
        ) { on -> repo.update { it.copy(maxDistanceKm = if (on) 25 else null) } }
        f.maxDistanceKm?.let { km ->
            Slider(
                value = km.toFloat(),
                onValueChange = { v -> repo.update { it.copy(maxDistanceKm = v.roundToInt()) } },
                valueRange = 1f..150f,
            )
        }

        FieldLabel("Ciudades (opcional)")
        ListField(
            initial = f.cities,
            placeholder = "Lima, Callao",
        ) { list -> repo.update { it.copy(cities = list) } }
    }
}

@Composable
private fun LifestyleSection(f: Filters, repo: FilterRepository) {
    Section("Estilo de vida e intención") {
        FieldLabel("Fumar")
        SingleChips(SmokingPref.entries, f.smoking, { it.label }) { v -> repo.update { it.copy(smoking = v) } }

        FieldLabel("Qué busca")
        MultiChips(LookingFor.entries, f.lookingFor, { it.label }) { set -> repo.update { it.copy(lookingFor = set) } }

        FieldLabel("Hijos")
        SingleChips(KidsPref.entries, f.kids, { it.label }) { v -> repo.update { it.copy(kids = v) } }
    }
}

@Composable
private fun KeywordsSection(f: Filters, repo: FilterRepository) {
    Section("Palabras clave", "Se buscan en todo el texto del perfil, sin importar tildes ni mayúsculas.") {
        FieldLabel("Suman puntos ★")
        ListField(f.likeKeywords, "gatos, trekking, café") { list -> repo.update { it.copy(likeKeywords = list) } }
        FieldLabel("Descartan ✗")
        ListField(f.blockKeywords, "solo amistad, onlyfans") { list -> repo.update { it.copy(blockKeywords = list) } }
    }
}

@Composable
private fun BehaviourSection(f: Filters, repo: FilterRepository) {
    Section("Cómo decide") {
        FieldLabel("Si el perfil no muestra un dato que filtras")
        SingleChips(UnknownPolicy.entries, f.unknownPolicy, { it.label }) { v -> repo.update { it.copy(unknownPolicy = v) } }

        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        SwitchRow(
            title = "Leer el perfil completo",
            subtitle = "En automático, si falta un dato desplaza el perfil para buscarlo antes de decidir.",
            checked = f.deepRead,
        ) { on -> repo.update { it.copy(deepRead = on) } }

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
    }
}

@Composable
private fun AppsSection(f: Filters, repo: FilterRepository) {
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
    Section("Último perfil leído", "Sirve para ver qué entendió el agente y ajustar si alguna app muestra los datos distinto.") {
        if (last == null) {
            Text("Todavía nada. Abre la demo o una app de citas.", color = Muted, fontSize = 14.sp)
            return@Section
        }
        val p = last.profile
        val e = last.evaluation
        val color = when (e.decision) {
            Decision.LIKE -> Good
            Decision.NOPE -> Bad
            Decision.REVIEW -> Warn
        }
        Text("${last.appLabel} · ${p.name ?: "?"}, ${p.age ?: "?"}", fontWeight = FontWeight.Medium)
        Text("${e.decision.label} · ${e.score}%", color = color, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        Text(e.summary, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))

        Spacer(Modifier.height(10.dp))
        val fields = listOf(
            "Género" to p.gender?.label,
            "Ciudad" to p.city,
            "Distancia" to p.distanceKm?.let { "${it.roundToInt()} km" },
            "Fuma" to p.smoking?.label,
            "Busca" to p.lookingFor?.label,
            "Hijos" to p.kids?.label,
        )
        fields.forEach { (k, v) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                Text(k, color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(v ?: "no detectado", fontSize = 13.sp, color = if (v == null) Warn else Color.Unspecified)
            }
        }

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

/** Campo de texto separado por comas que guarda la lista mientras escribes. */
@Composable
private fun ListField(initial: List<String>, placeholder: String, onChange: (List<String>) -> Unit) {
    var text by remember(initial.isEmpty()) { mutableStateOf(initial.joinToString(", ")) }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it; onChange(parseList(it)) },
        placeholder = { Text(placeholder, color = Muted) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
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
