package dev.swipelab.agent.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dev.swipelab.agent.data.HistoryStore
import dev.swipelab.agent.data.SettingsRepository

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repo = SettingsRepository.get(this)
        val history = HistoryStore.get(this)
        setContent {
            SwipeLabTheme {
                PanelScreen(repo, history)
            }
        }
    }
}
