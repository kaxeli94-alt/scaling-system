package app.lumo

import android.app.Activity
import android.net.Uri
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

data class ArtColors(val vibrant: Color, val muted: Color)

private fun fixAccent(c: Color, dark: Boolean): Color =
    if (dark) { if (c.luminance() < 0.35f) lerp(c, Color.White, 0.45f) else c }
    else { if (c.luminance() > 0.35f) lerp(c, Color.Black, 0.45f) else c }

@Composable
fun LumoTheme(s: Settings, art: ArtColors?, content: @Composable () -> Unit) {
    val dark = s.mode != 1
    val a = if (s.adaptive) art else null
    val vib = a?.vibrant ?: Accents[s.accent]
    val tint = if (dark) (a?.muted ?: Accents[s.accent]) else vib
    val bgT = when (s.mode) {
        2 -> Color.Black
        1 -> lerp(Color(0xFFFBF9FF), tint, 0.16f)
        else -> lerp(Color(0xFF0C0C0F), tint, 0.24f)
    }
    val bg by animateColorAsState(bgT, tween(500), label = "bg")
    val acc by animateColorAsState(fixAccent(vib, dark), tween(500), label = "acc")
    val surf = if (dark) lerp(bg, Color.White, 0.08f) else lerp(bg, Color.Black, 0.05f)
    val scheme = if (dark) darkColorScheme(
        primary = acc, onPrimary = Color.Black, background = bg, surface = surf,
        onBackground = Color(0xFFF2F0F7), onSurface = Color(0xFFF2F0F7),
        surfaceVariant = surf, onSurfaceVariant = Color(0xFFB9B6C2)
    ) else lightColorScheme(
        primary = acc, onPrimary = Color.White, background = bg, surface = surf,
        onBackground = Color(0xFF16141C), onSurface = Color(0xFF16141C),
        surfaceVariant = surf, onSurfaceVariant = Color(0xFF5E5A69)
    )
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let { w ->
            val c = WindowCompat.getInsetsController(w, view)
            c.isAppearanceLightStatusBars = !dark
            c.isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun rememberArtTint(uri: Uri?): Color? {
    val bmp = rememberArt(uri, 96)
    return produceState<Color?>(null, bmp) {
        val b = bmp
        value = if (b == null) null else withContext(Dispatchers.Default) {
            val pal = Palette.from(b).generate()
            val fb = pal.getDominantColor(0xFFB69CFF.toInt())
            Color(pal.getVibrantColor(fb))
        }
    }.value
}
