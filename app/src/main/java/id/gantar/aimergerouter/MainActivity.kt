package id.gantar.aimergerouter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import id.gantar.aimergerouter.data.ProviderRepository
import id.gantar.aimergerouter.ui.AiMergeTheme
import id.gantar.aimergerouter.ui.ChatScreen
import id.gantar.aimergerouter.ui.ImageScreen
import id.gantar.aimergerouter.ui.InfoScreen
import id.gantar.aimergerouter.ui.ProvidersScreen
import id.gantar.aimergerouter.vm.ChatViewModel
import id.gantar.aimergerouter.vm.ProviderViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ProviderRepository.get(this) // pastikan preset + key sudah dimuat sebelum UI tampil
        setContent {
            AiMergeTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Root()
                }
            }
        }
    }
}

@Composable
private fun Root() {
    var tab by remember { mutableIntStateOf(0) }
    val chatViewModel: ChatViewModel = viewModel()
    val providerViewModel: ProviderViewModel = viewModel()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("AI Merge", style = MaterialTheme.typography.titleLarge)
            Text(
                "1 app, banyak provider",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            when (tab) {
                0 -> ChatScreen(chatViewModel)
                1 -> ProvidersScreen(providerViewModel)
                2 -> ImageScreen(providerViewModel)
                else -> InfoScreen(providerViewModel)
            }
        }

        NavigationBar {
            val labels = listOf("💬" to "Chat", "🔌" to "Provider", "🖼️" to "Gambar", "ℹ️" to "Info")
            labels.forEachIndexed { index, (emoji, label) ->
                NavigationBarItem(
                    selected = tab == index,
                    onClick = { tab = index },
                    icon = { Text(emoji, fontSize = 18.sp) },
                    label = { Text(label, fontSize = 11.sp) }
                )
            }
        }
    }
}
