@file:OptIn(ExperimentalMaterial3Api::class)

package dev.swipelab.agent.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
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
            onOpenDemo = { openDemo(ctx) },
            evaluated = stats.evaluated,
            likes = stats.suggestedLike,
            nopes = stats.suggestedNope,
            autoActions = stats.autoLikes + stats.autoNopes,
        )

        WhoSection(f, repo)
        LifestyleSection(f, repo)
        KeywordsSection(f, repo)
        BehaviourSection(f, repo)
        AppsSection(f, repo)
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
    evaluated: Int,
    likes: Int,
    nopes: Int,
    autoActions: Int,
) {
    Section(
        title = if (serviceOn) "● Servicio activo" else "○ Servicio desactivado",
        subtitle = if (serviceOn) {
            "Abre una app de citas habilitada y verás la tarjeta arriba."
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
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text(
            "Esta sesión: $evaluated perfiles · ✓ $likes · ✗ $nopes · $autoActions acciones automáticas (demo)",
            fontSize = 13.sp,
            color = Muted,
        )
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
            title = "Modo automático en la demo",
            subtitle = "En SwipeLab Demo el agente toca ✗ o ❤ por sí mismo. En apps reales siempre decides tú.",
            checked = f.autoInDemo,
        ) { on -> repo.update { it.copy(autoInDemo = on) } }
        if (f.autoInDemo) {
            FieldLabel("Pausa antes de actuar", "${"%.1f".format(f.actionDelayMs / 1000f)} s")
            Slider(
                value = f.actionDelayMs.toFloat(),
                onValueChange = { v -> repo.update { it.copy(actionDelayMs = (v / 100).roundToInt() * 100) } },
                valueRange = 500f..4000f,
            )
        }
    }
}

@Composable
private fun AppsSection(f: Filters, repo: FilterRepository) {
    Section("Apps donde trabaja", "En las demás apps el agente no lee nada.") {
        TargetApps.all.forEach { app ->
            SwitchRow(
                title = app.label,
                subtitle = if (app.autoAllowed) "Asistente + automático" else "Solo asistente",
                checked = app.pkg in f.enabledApps,
            ) { on ->
                repo.update { it.copy(enabledApps = if (on) it.enabledApps + app.pkg else it.enabledApps - app.pkg) }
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

private fun openDemo(ctx: Context) {
    val intent = ctx.packageManager.getLaunchIntentForPackage(TargetApps.DEMO_PKG)
    if (intent != null) ctx.startActivity(intent)
}
