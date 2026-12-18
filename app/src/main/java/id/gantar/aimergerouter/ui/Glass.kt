package id.gantar.aimergerouter.ui

import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex

/**
 * "Liquid glass" versi hemat RAM. Perangkat target (Samsung SM-A025F, Android 10)
 * tidak mendukung RenderEffect, dan blur real-time di layer besar bikin drop frame,
 * jadi efek kaca dibangun dari tiga bahan statis:
 *  1. panel translusen (alpha tetap, tidak berubah saat scroll),
 *  2. hairline putih di tepi atas sebagai highlight lipatan kaca,
 *  3. scrim gelap lembut di atas wallpaper supaya teks tetap kontras.
 * Wallpaper sendiri di-parallax lewat graphicsLayer di MainActivity, bukan blur.
 */
@Composable
fun duskScrim(modifier: Modifier = Modifier): Modifier = modifier.background(
    Brush.verticalGradient(
        colors = listOf(Color(0x6E12081F), Color(0x4D12081F), Color(0x8C12081F))
    )
)

/**
 * Panel kaca dasar. [strong] dipakai untuk elemen yang perlu kontras lebih
 * (bar composer, bar navigasi) atau item provider yang aktif.
 */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    padding: Dp = 14.dp,
    strong: Boolean = false,
    radius: Dp = 24.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val glass = LocalGlass.current
    val fill = if (strong) glass.panelStrong else glass.panel
    Column(
        modifier = modifier
            .background(fill, RoundedCornerShape(radius))
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(glass.outline, Color(0x14FFFFFF))
                ),
                shape = RoundedCornerShape(radius)
            )
            .padding(padding),
        content = content
    )
}

/** Bar kaca horizontal (composer, header kecil) dengan sudut dan highlight yang sama. */
@Composable
fun GlassBar(
    modifier: Modifier = Modifier,
    padding: Dp = 10.dp,
    radius: Dp = 26.dp,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    val glass = LocalGlass.current
    androidx.compose.foundation.layout.Row(
        modifier = modifier
            .background(glass.panelStrong, RoundedCornerShape(radius))
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(glass.outline, Color(0x14FFFFFF))
                ),
                shape = RoundedCornerShape(radius)
            )
            .padding(padding),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/** Chip kecil untuk metadata (versi, jumlah provider, status). */
@Composable
fun GlassChip(text: String, modifier: Modifier = Modifier, muted: Boolean = false) {
    val glass = LocalGlass.current
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = if (muted) glass.onPanelMuted else glass.onPanel,
        modifier = modifier
            .background(
                if (muted) Color(0x1FFFFFFF) else Color(0x2EFFFFFF),
                RoundedCornerShape(999.dp)
            )
            .border(1.dp, glass.outline, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

/** Lapisan penuh-layar di belakang seluruh UI: wallpaper + scrim + parallax lembut. */
@Composable
fun WallpaperLayer(parallaxTabs: Int = 0, dark: Boolean = false, content: @Composable () -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val shiftPx = with(density) { (parallaxTabs * 14).dp.toPx() }
    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().zIndex(0f)) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(
                    id = id.gantar.aimergerouter.R.drawable.wallpaper_dusk
                ),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // skala sedikit lebih besar supaya geseran tak membuka tepi kanvas
                        scaleX = 1.08f
                        scaleY = 1.08f
                        translationY = -shiftPx
                    }
            )
            // di mode gelap wallpaper diredupkan ekstra supaya panel gelap tetap kontras
            Box(modifier = Modifier.fillMaxSize().then(duskScrim()).then(if (dark) Modifier.background(Color(0x66000000)) else Modifier))
        }
        Box(modifier = Modifier.fillMaxSize().zIndex(1f), content = { content() })
    }
}
