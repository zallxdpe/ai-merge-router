package id.gantar.aimergerouter.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Palet malam senja, diambil langsung dari wallpaper: langit ungu gelap di atas,
 * cahaya oranye matahari terbenam, rumput hijau di bawah. Dipakai di seluruh UI
 * supaya panel glass nyatu dengan latar foto, bukan lepas dari tema.
 */
object DuskPalette {
    val SkyDeep = Color(0xFF170B2E)      // langit paling atas
    val Violet = Color(0xFF6E4B8E)       // ungu langit senja
    val Amber = Color(0xFFE0863C)        // matahari
    val AmberBright = Color(0xFFECB169)  // highlight hangat
    val AmberText = Color(0xFFA4500F)    // teks aksen di tema terang
    val Meadow = Color(0xFF5E8C3A)       // rumput ladang bunga
}

/** Warna panel glass: putih susu di tema terang, gelap keunguan di tema gelap. */
@Immutable
data class GlassColors(
    val panel: Color,
    val panelStrong: Color,
    val outline: Color,
    val onPanel: Color,
    val onPanelMuted: Color
)

private val LightGlass = GlassColors(
    panel = Color(0xBBF5EDE2),
    panelStrong = Color(0xD9F8F0E5),
    outline = Color(0x59FFFFFF),
    onPanel = Color(0xFF2B1B10),
    onPanelMuted = Color(0xFF7A6455)
)

private val DarkGlass = GlassColors(
    panel = Color(0xA81C1230),
    panelStrong = Color(0xC5241740),
    outline = Color(0x42FFFFFF),
    onPanel = Color(0xFFF3EADB),
    onPanelMuted = Color(0xFFB7A79B)
)

val LocalGlass = staticCompositionLocalOf { LightGlass }

private val LightColors = lightColorScheme(
    primary = DuskPalette.AmberText,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE3C2),
    onPrimaryContainer = Color(0xFF4A2405),
    secondary = Color(0xFF55683B),
    onSecondary = Color.White,
    surface = Color(0xFFF8EFE4),
    surfaceVariant = Color(0xFFEBDCC9),
    onSurface = Color(0xFF2B1B10),
    onSurfaceVariant = Color(0xFF7A6455),
    background = Color(0xFF17102A),
    onBackground = Color(0xFFF3EADB),
    error = Color(0xFFB3261E)
)

private val DarkColors = darkColorScheme(
    primary = DuskPalette.AmberBright,
    onPrimary = Color(0xFF3A1D04),
    primaryContainer = Color(0xFF5A3A12),
    onPrimaryContainer = Color(0xFFFFE3C2),
    secondary = Color(0xFFB6C79A),
    surface = Color(0xFF1C1230),
    surfaceVariant = Color(0xFF2A1D42),
    onSurface = Color(0xFFF3EADB),
    onSurfaceVariant = Color(0xFFB7A79B),
    background = Color(0xFF170B2E),
    onBackground = Color(0xFFF3EADB),
    error = Color(0xFFF2B8B5)
)

private val AiTypography = Typography(
    titleLarge = TextStyle(fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 12.5.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun AiMergeTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = AiTypography,
        content = content
    )
}

/** Sediakan warna glass di scope komposisi; dipanggil sekali di akar aplikasi. */
@Composable
fun ProvideGlass(dark: Boolean, content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(
        LocalGlass provides if (dark) DarkGlass else LightGlass,
        content = content
    )
}
