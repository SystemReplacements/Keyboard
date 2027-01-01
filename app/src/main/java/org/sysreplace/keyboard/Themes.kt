package org.sysreplace.keyboard

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import org.sysreplace.common.SRSettings
import org.sysreplace.common.appScheme
import kotlin.random.Random

/** The keyboard's look: "system" follows the app theme (light or dark), or one of its own themes. */
fun keyboardStyle() = SRSettings.string("kb_style", "system")

val KEYBOARD_STYLES = listOf("system" to "Like the app (light or dark)", "blue" to "Blue", "lightblue" to "Light blue", "space" to "Space")

/** Colors for the keyboard, and whether they are dark (for the navigation bar's buttons). */
fun keyboardScheme(ctx: Context, style: String, systemDark: Boolean): Pair<ColorScheme, Boolean> = when (style) {
    "blue" -> appScheme(ctx, true).copy(
        primary = Color(0xFF8CC8FF), onPrimary = Color(0xFF0A2A5E),
        surfaceContainer = Color(0xFF0D47A1), surfaceContainerHigh = Color(0xFF0B3C8A),
        surfaceContainerHighest = Color(0xFF1F62C6), surfaceVariant = Color(0xFF4A86E0),
        secondaryContainer = Color(0xFF16529F), onSecondaryContainer = Color(0xFFE3EEFF),
        onSurface = Color.White, onSurfaceVariant = Color(0xFFBFD6F7), outlineVariant = Color(0x55FFFFFF),
    ) to true
    "lightblue" -> appScheme(ctx, false).copy(
        primary = Color(0xFF1565C0), onPrimary = Color.White,
        surfaceContainer = Color(0xFFD6E8FC), surfaceContainerHigh = Color(0xFFC3DCF8),
        surfaceContainerHighest = Color(0xFFF5FAFF), surfaceVariant = Color(0xFF9CC3EE),
        secondaryContainer = Color(0xFFA9CDF5), onSecondaryContainer = Color(0xFF0B2E5C),
        tertiaryContainer = Color(0xFF90C2F2), onTertiaryContainer = Color(0xFF0B2E5C),
        onSurface = Color(0xFF0D2440), onSurfaceVariant = Color(0xFF3F5D80), outlineVariant = Color(0x33154A8A),
    ) to false
    "space" -> appScheme(ctx, true).copy(
        primary = Color(0xFFA594FF), onPrimary = Color(0xFF15103D),
        surfaceContainer = SPACE_BOTTOM, surfaceContainerHigh = Color(0xFF1C1748),
        // Solid keys: stars behind a letter would look like accents. They show between the keys and in the top bar.
        surfaceContainerHighest = Color(0xFF2B2760), surfaceVariant = Color(0xFF4A4495),
        secondaryContainer = Color(0xFF3B2F80), onSecondaryContainer = Color(0xFFE6E0FF),
        onSurface = Color(0xFFF4F2FF), onSurfaceVariant = Color(0xFFBDB8E0), outlineVariant = Color(0x40FFFFFF),
    ) to true
    else -> appScheme(ctx, systemDark) to systemDark
}

private val SPACE_TOP = Color(0xFF05061A)
private val SPACE_BOTTOM = Color(0xFF1B1242)

private class Star(val x: Float, val y: Float, val r: Float, val a: Float)
private val STARS = Random(42).let { rnd -> List(110) { Star(rnd.nextFloat(), rnd.nextFloat(), 0.5f + rnd.nextFloat() * rnd.nextFloat() * 1.6f, 0.35f + rnd.nextFloat() * 0.65f) } }

/** The keyboard's background: plain for most themes, a night sky with stars and a faint nebula for Space. */
fun Modifier.keyboardBackground(style: String, color: Color): Modifier = drawBehind {
    if (style != "space") { drawRect(color); return@drawBehind }
    drawRect(Brush.verticalGradient(listOf(SPACE_TOP, SPACE_BOTTOM)))
    drawCircle(Brush.radialGradient(listOf(Color(0x405B3FD9), Color.Transparent), Offset(size.width * 0.78f, size.height * 0.3f), size.width * 0.45f),
        size.width * 0.45f, Offset(size.width * 0.78f, size.height * 0.3f))
    drawCircle(Brush.radialGradient(listOf(Color(0x30D94F9C), Color.Transparent), Offset(size.width * 0.15f, size.height * 0.85f), size.width * 0.35f),
        size.width * 0.35f, Offset(size.width * 0.15f, size.height * 0.85f))
    for (s in STARS) drawCircle(Color.White.copy(alpha = s.a), s.r * density, Offset(s.x * size.width, s.y * size.height))
}
