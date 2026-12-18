package com.youssef.barq

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * The tokens.
 *
 * The neutrals are the spec's own, because the home screen is being brought to that standard:
 * a dark ground, panels a shade above it, a hairline stroke and three levels of text. The accent
 * is برق's, which is the one substitution the brief allows.
 */
object Tokens {
    val Accent = Color(0xFFFA2D48)
    val OnAccent = Color(0xFFFFFFFF)
    val Ground = Color(0xFF0B1020)
    val Surface = Color(0xFF141B2E)
    val Surface2 = Color(0xFF1B2438)
    val Stroke = Color(0xFF26314A)
    val Text = Color(0xFFE9EEF9)
    val Text2 = Color(0xFF9AA7C2)
    val Text3 = Color(0xFF6E7B96)
    val Error = Color(0xFFFF8A80)
}

val PlexArabic = FontFamily(
    Font(R.font.ibm_plex_sans_arabic_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_sans_arabic_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_sans_arabic_semibold, FontWeight.SemiBold),
    Font(R.font.ibm_plex_sans_arabic_bold, FontWeight.Bold)
)

private val BarqType = Typography(
    // The font at the scale level, so every style the app does not name - Button's labelLarge,
    // TextField's bodyLarge, a Text with no style - is Plex Arabic too and not the default.
    fontFamily = PlexArabic,
    headlineMedium = TextStyle(fontFamily = PlexArabic, fontWeight = FontWeight.Bold, fontSize = 24.sp),
    titleMedium = TextStyle(fontFamily = PlexArabic, fontWeight = FontWeight.Bold, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = PlexArabic, fontWeight = FontWeight.Normal, fontSize = 13.sp),
    labelSmall = TextStyle(fontFamily = PlexArabic, fontWeight = FontWeight.Normal, fontSize = 12.sp)
)

@Composable
fun BarqTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Tokens.Accent,
            background = Tokens.Ground,
            surface = Tokens.Surface,
            onBackground = Tokens.Text,
            onSurface = Tokens.Text,
            surfaceVariant = Tokens.Surface2,
            onSurfaceVariant = Tokens.Text2,
            error = Tokens.Error
        ),
        typography = BarqType,
        content = content
    )
}
