package com.youssef.barq

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * The tokens, and nothing else.
 *
 * The interface is a placeholder until his reference arrives: what is fixed here is only what the
 * engine and the skeleton need - the accent, the type family and the ground - so that swapping in
 * the real design is a change of one file, not a rewrite.
 */
object Tokens {
    val Accent = Color(0xFFFA2D48)
    val Ink = Color(0xFF0A0A0A)
    val Muted = Color(0xFF8A8A8E)
    val Ground = Color(0xFFF2F2F7)
    val Panel = Color(0xFFFFFFFF)
    val Line = Color(0xFFE6E6EB)
}

val PlexArabic = FontFamily(
    Font(R.font.ibm_plex_sans_arabic_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_sans_arabic_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_sans_arabic_semibold, FontWeight.SemiBold),
    Font(R.font.ibm_plex_sans_arabic_bold, FontWeight.Bold)
)

private val BarqType = Typography(
    headlineMedium = TextStyle(fontFamily = PlexArabic, fontWeight = FontWeight.SemiBold, fontSize = 26.sp),
    titleMedium = TextStyle(fontFamily = PlexArabic, fontWeight = FontWeight.Medium, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = PlexArabic, fontWeight = FontWeight.Normal, fontSize = 14.sp),
    labelSmall = TextStyle(fontFamily = PlexArabic, fontWeight = FontWeight.Normal, fontSize = 12.sp)
)

@Composable
fun BarqTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Tokens.Accent,
            background = Tokens.Ground,
            surface = Tokens.Panel,
            onBackground = Tokens.Ink,
            onSurface = Tokens.Ink,
            surfaceVariant = Tokens.Ground,
            onSurfaceVariant = Tokens.Muted
        ),
        typography = BarqType,
        content = content
    )
}
