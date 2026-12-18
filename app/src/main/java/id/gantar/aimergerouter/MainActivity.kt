package id.gantar.aimergerouter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import id.gantar.aimergerouter.data.ProviderRepository
import id.gantar.aimergerouter.ui.AiMergeTheme
import id.gantar.aimergerouter.ui.ChatScreen
import id.gantar.aimergerouter.ui.GlassBar
import id.gantar.aimergerouter.ui.GlassChip
import id.gantar.aimergerouter.ui.ImageScreen
import id.gantar.aimergerouter.ui.InfoScreen
import id.gantar.aimergerouter.ui.LocalGlass
import id.gantar.aimergerouter.ui.ProvideGlass
import id.gantar.aimergerouter.ui.ProvidersScreen
import id.gantar.aimergerouter.ui.WallpaperLayer
import id.gantar.aimergerouter.vm.ChatViewModel
import id.gantar.aimergerouter.vm.ProviderViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ProviderRepository.get(this) // pastikan preset + key dimuat sebelum UI tampil
        setContent {
            val dark = isSystemInDarkTheme()
            AiMergeTheme(dark = dark) {
                ProvideGlass(dark = dark) {
                    Root()
                }
            }
        }
    }
}

private data class TabSpec(val label: String, val icon: Int)

@Composable
private fun Root() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val chatViewModel: ChatViewModel = viewModel()
    val providerViewModel: ProviderViewModel = viewModel()
    val glass = LocalGlass.current

    val tabs = remember {
        listOf(
            TabSpec("Chat", R.drawable.ic_tab_chat),
            TabSpec("Provider", R.drawable.ic_tab_key),
            TabSpec("Gambar", R.drawable.ic_tab_image),
            TabSpec("Info", R.drawable.ic_tab_info)
        )
    }

    WallpaperLayer(parallaxTabs = tab, dark = isSystemInDarkTheme()) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Header()
            Box(modifier = Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        val dir = if (targetState > initialState) 1 else -1
                        (fadeIn(tween(200)) + slideInVertically(tween(220)) { it / 14 * dir }) togetherWith
                            (fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 16 * dir })
                    },
                    label = "tab-content"
                ) { current ->
                    // Parallax lembut: wallpaper bergeser beberapa dp per tab lewat layer di bawah.
                    when (current) {
                        0 -> ChatScreen(chatViewModel)
                        1 -> ProvidersScreen(providerViewModel)
                        2 -> ImageScreen(providerViewModel)
                        else -> InfoScreen(providerViewModel)
                    }
                }
            }
        }

        GlassBar(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 18.dp)
                .padding(bottom = 10.dp)
                .fillMaxWidth()
                .height(62.dp),
            padding = 6.dp
        ) {
            tabs.forEachIndexed { index, spec ->
                val selected = tab == index
                val tint = if (selected) MaterialTheme.colorScheme.primary
                else glass.onPanelMuted
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clickable { tab = index }
                        .then(
                            if (selected) Modifier.background(
                                androidx.compose.ui.graphics.Color(0x24FFFFFF),
                                RoundedCornerShape(20.dp)
                            ) else Modifier
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        painter = painterResource(id = spec.icon),
                        contentDescription = spec.label,
                        tint = tint,
                        modifier = Modifier.size(21.dp)
                    )
                    Text(
                        text = spec.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = tint,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                if (index != tabs.lastIndex) Box(modifier = Modifier.width(2.dp))
            }
        }
    }
    }
}

@Composable
private fun Header() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Text(
                text = "AI Merge",
                style = MaterialTheme.typography.titleLarge,
                color = androidx.compose.ui.graphics.Color(0xFFF6EADB)
            )
            Text(
                text = "1 app, banyak provider gratis",
                style = MaterialTheme.typography.bodySmall,
                color = androidx.compose.ui.graphics.Color(0xCCF6EADB)
            )
        }
        GlassChip(text = "v" + BuildConfig.VERSION_NAME)
    }
}
