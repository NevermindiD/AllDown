package it.uvd.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Colour tokens from docs/mockups/full-app/tokens.md. */
class UvdColors(
    val bg: Color, val sf: Color, val tx: Color, val mu: Color, val bd: Color, val bi: Color,
    val ac: Color, val on: Color, val pc: Color, val ok: Color, val er: Color, val ec: Color, val tr: Color,
)

val UvdLight = UvdColors(
    bg = Color(0xFFF3F3F3), sf = Color(0xFFFFFFFF), tx = Color(0xFF1A1A1A), mu = Color(0xFF5C5C5C),
    bd = Color(0xFFE0E0E0), bi = Color(0xFF8A8A8A), ac = Color(0xFF0F6CBD), on = Color(0xFFFFFFFF),
    pc = Color(0xFFE5EFF9), ok = Color(0xFF0E700E), er = Color(0xFFB3261E), ec = Color(0xFFFCEBEA),
    tr = Color(0xFFDADADA),
)
val UvdDark = UvdColors(
    bg = Color(0xFF1C1C1C), sf = Color(0xFF262626), tx = Color(0xFFF2F2F2), mu = Color(0xFFB3B3B3),
    bd = Color(0xFF3A3A3A), bi = Color(0xFF8E8E8E), ac = Color(0xFF60CDFF), on = Color(0xFF00243A),
    pc = Color(0xFF1E3A4D), ok = Color(0xFF6CCB5F), er = Color(0xFFFF9A92), ec = Color(0xFF3E2321),
    tr = Color(0xFF474747),
)

/** Type scale (desktop sizes; line height 1.35). */
object UvdType {
    private fun s(size: Int, w: FontWeight) = TextStyle(fontSize = size.sp, fontWeight = w, lineHeight = (size * 1.35f).sp)
    val screenTitle = s(26, FontWeight.Medium)
    val listTitle = s(18, FontWeight.Medium)
    val body = s(14, FontWeight.Normal)
    val itemTitle = s(14, FontWeight.SemiBold)
    val button = s(14, FontWeight.SemiBold)
    val primaryButton = s(17, FontWeight.Bold)
    val label = s(12, FontWeight.SemiBold)
    val secondary = s(13, FontWeight.Normal)
}

object UvdSpace { val s4 = 4.dp; val s6 = 6.dp; val s8 = 8.dp; val s12 = 12.dp; val s16 = 16.dp; val s24 = 24.dp }

object UvdShapes {
    val panel = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
    val control = androidx.compose.foundation.shape.RoundedCornerShape(10.dp)
    val pill = androidx.compose.foundation.shape.RoundedCornerShape(percent = 50)
    val navIndicator = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
}

/** Control heights: desktop (wide) vs touch (narrow / Android). */
class UvdMetrics(val button: androidx.compose.ui.unit.Dp, val field: androidx.compose.ui.unit.Dp, val primary: androidx.compose.ui.unit.Dp, val touch: Boolean = false) {
    companion object {
        val Desktop = UvdMetrics(36.dp, 40.dp, 48.dp)
        val Touch = UvdMetrics(48.dp, 48.dp, 56.dp, touch = true)
    }
}

val LocalUvdColors = staticCompositionLocalOf { UvdLight }
val LocalUvdMetrics = staticCompositionLocalOf { UvdMetrics.Desktop }

object Uvd {
    val colors: UvdColors @Composable @ReadOnlyComposable get() = LocalUvdColors.current
    val metrics: UvdMetrics @Composable @ReadOnlyComposable get() = LocalUvdMetrics.current
}

@Composable
fun UvdTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val c = if (dark) UvdDark else UvdLight
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        background = c.bg, surface = c.sf, onBackground = c.tx, onSurface = c.tx, primary = c.ac, onPrimary = c.on,
        primaryContainer = c.pc, outline = c.bi, outlineVariant = c.bd, error = c.er, onSurfaceVariant = c.mu,
    )
    CompositionLocalProvider(LocalUvdColors provides c) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
