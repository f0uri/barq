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
    /** The brand red. Strokes, tints, progress, icons and thumbnails: non-text, so 3:1 applies. */
    val Accent = Color(0xFFFA2D48)

    /**
     * The same red, darker, for a fill that carries white text.
     *
     * White on [Accent] measures 3.79:1, under the 4.5:1 floor for text below 18pt (14pt bold),
     * which is every button label in the app. This one measures 4.71:1. It is the value he already
     * uses in nazla and tv for exactly this, not a new one.
     */
    val AccentFill = Color(0xFFE0223B)

    /**
     * The accent as text, on the dark surfaces.
     *
     * [Accent] as text measures 4.51:1 on [Surface] and 4.99:1 on [Ground], but 4.08:1 on
     * [Surface2], under the 4.5:1 floor. This one measures 5.30 / 5.85 / 4.79 on those three. It is
     * the value nazla and tv use for the same job; the name is the role, not the app.
     */
    val AccentText = Color(0xFFFF4D63)
    val OnAccent = Color(0xFFFFFFFF)
    val Ground = Color(0xFF0B1020)
    val Surface = Color(0xFF141B2E)
    val Surface2 = Color(0xFF1B2438)
    val Stroke = Color(0xFF26314A)
    val Text = Color(0xFFE9EEF9)
    val Text2 = Color(0xFF9AA7C2)
    /**
     * The quiet text: placeholders and the version line.
     *
     * It was #6E7B96, which measured 3.64:1 on [Surface2], 4.03:1 on [Surface] and 4.45:1 on
     * [Ground] - under the 4.5:1 floor on all three. This one measures 4.76 / 5.26 / 5.82.
     */
    val Text3 = Color(0xFF828FA9)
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
