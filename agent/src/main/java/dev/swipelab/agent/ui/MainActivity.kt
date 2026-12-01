package dev.swipelab.agent.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dev.swipelab.agent.data.FilterRepository

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repo = FilterRepository.get(this)
        setContent {
            SwipeLabTheme {
                PanelScreen(repo)
            }
        }
    }
}
