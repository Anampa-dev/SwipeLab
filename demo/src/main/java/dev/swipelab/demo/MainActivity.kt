package dev.swipelab.demo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Purple = Color(0xFF7C4DFF)
private val Bg = Color(0xFF16141B)
private val CardBg = Color(0xFF23202A)
private val Muted = Color(0xFFA9A3B8)

// Nombres accesibles de los botones: el agente los encuentra con ButtonMatcher, igual que en una app real.
private const val LIKE_DESC = "Me gusta"
private const val NOPE_DESC = "Pasar"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Purple)) {
                DemoScreen()
            }
        }
    }
}

@Composable
private fun DemoScreen() {
    var seed by remember { mutableIntStateOf(7) }
    val profiles = remember(seed) { DemoProfiles.generate(seed) }
    var index by remember(seed) { mutableIntStateOf(0) }
    var likes by remember(seed) { mutableIntStateOf(0) }
    var nopes by remember(seed) { mutableIntStateOf(0) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .padding(horizontal = 16.dp),
    ) {
        // Espacio para la tarjeta flotante del agente
        Spacer(Modifier.height(150.dp))

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("SwipeLab Demo", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
            Text("❤ $likes   ✗ $nopes   quedan ${profiles.size - index}", color = Muted, fontSize = 13.sp)
        }
        Text("Perfiles ficticios generados para pruebas", color = Muted, fontSize = 11.sp)
        Spacer(Modifier.height(10.dp))

        if (index < profiles.size) {
            AnimatedContent(
                targetState = index,
                transitionSpec = {
                    (slideInHorizontally(tween(220)) { it / 3 } + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(180)) { -it / 3 } + fadeOut(tween(180)))
                },
                label = "card",
                modifier = Modifier.weight(1f),
            ) { i ->
                ProfileCard(profiles[i])
            }

            Row(
                Modifier.fillMaxWidth().padding(vertical = 18.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                FloatingActionButton(
                    onClick = { nopes++; index++ },
                    containerColor = Color.White,
                    shape = CircleShape,
                    modifier = Modifier.size(72.dp).semantics { contentDescription = NOPE_DESC },
                ) {
                    Icon(Icons.Filled.Close, contentDescription = null, tint = Purple, modifier = Modifier.size(34.dp))
                }
                FloatingActionButton(
                    onClick = { likes++; index++ },
                    containerColor = Purple,
                    shape = CircleShape,
                    modifier = Modifier.size(72.dp).semantics { contentDescription = LIKE_DESC },
                ) {
                    Icon(Icons.Filled.Favorite, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
                }
            }
        } else {
            Column(
                Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Se acabaron los perfiles", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("❤ $likes  ·  ✗ $nopes", color = Muted, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
                Spacer(Modifier.height(20.dp))
                Button(onClick = { seed++ }) { Text("Generar perfiles nuevos") }
            }
        }
    }
}

@Composable
private fun ProfileCard(p: DemoProfile) {
    Card(
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = CardBg),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color.hsv(p.hue, 0.55f, 0.85f), Color.hsv((p.hue + 40f) % 360f, 0.7f, 0.45f))
                    )
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(p.name.take(1), color = Color.White.copy(alpha = 0.9f), fontSize = 96.sp, fontWeight = FontWeight.Bold)
        }

        Column(Modifier.padding(18.dp)) {
            Text("${p.name}, ${p.age}", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(p.gender, color = Muted, fontSize = 14.sp)
            Text("En ${p.city} · a ${p.km} km", color = Color.White, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
            Text(p.bio, color = Color.White, fontSize = 15.sp, modifier = Modifier.padding(top = 10.dp))
            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Color(0x22FFFFFF))
            InfoRow("🚬", "Fuma: ${p.smoking}")
            InfoRow("💞", "Busca: ${p.lookingFor}")
            InfoRow("👶", "Hijos: ${p.kids}")
        }
    }
}

@Composable
private fun InfoRow(icon: String, text: String) {
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(icon, fontSize = 15.sp)
        Text(text, color = Color.White, fontSize = 15.sp, modifier = Modifier.padding(start = 8.dp))
    }
}
