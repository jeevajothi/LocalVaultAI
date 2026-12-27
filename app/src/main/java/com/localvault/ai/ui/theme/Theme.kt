package com.localvault.ai.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.localvault.ai.data.model.FileCategory

val ObsidianBg = Color(0xFF0A101D)
val ObsidianSurface = Color(0xFF111A2E)
val ObsidianSurfaceVariant = Color(0xFF1A2540)
val ObsidianOutline = Color(0xFF283656)

val CyanPrimary = Color(0xFF38BDF8)
val IndigoAccent = Color(0xFF818CF8)
val EmeraldSuccess = Color(0xFF34D399)
val AmberWarning = Color(0xFFFBBF24)
val CoralError = Color(0xFFF87171)

private val DarkColorScheme = darkColorScheme(
    primary = CyanPrimary,
    onPrimary = Color(0xFF032030),
    primaryContainer = Color(0xFF0E3A56),
    onPrimaryContainer = Color(0xFFCDEEFF),
    secondary = IndigoAccent,
    onSecondary = Color(0xFF14184A),
    secondaryContainer = Color(0xFF262D66),
    onSecondaryContainer = Color(0xFFE0E4FF),
    tertiary = EmeraldSuccess,
    onTertiary = Color(0xFF052E1E),
    background = ObsidianBg,
    onBackground = Color(0xFFE7EDF7),
    surface = ObsidianSurface,
    onSurface = Color(0xFFE7EDF7),
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = Color(0xFF9FB0CE),
    outline = ObsidianOutline,
    outlineVariant = Color(0xFF1D2944),
    error = CoralError,
    onError = Color(0xFF3B0909)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF082F49),
    secondary = Color(0xFF4F46E5),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0E7FF),
    onSecondaryContainer = Color(0xFF1E1B4B),
    tertiary = Color(0xFF059669),
    onTertiary = Color.White,
    background = Color(0xFFF4F7FB),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFEAF0F8),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFDC2626),
    onError = Color.White
)

private val LocalVaultTypography = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 19.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp
    )
)

fun categoryColor(category: FileCategory): Color {
    return when (category) {
        FileCategory.DOCUMENTS -> Color(0xFF3B82F6)
        FileCategory.IMAGES -> Color(0xFFEC4899)
        FileCategory.VIDEO -> Color(0xFFA855F7)
        FileCategory.AUDIO -> Color(0xFF10B981)
        FileCategory.CODE -> Color(0xFF06B6D4)
        FileCategory.ARCHIVES -> Color(0xFFF59E0B)
        FileCategory.APKS -> Color(0xFFF97316)
        FileCategory.OTHER, FileCategory.ALL -> Color(0xFF64748B)
    }
}

@Composable
fun LocalVaultTheme(
    darkThemeOverride: Boolean? = null,
    content: @Composable () -> Unit
) {
    val useDark = darkThemeOverride ?: isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = if (useDark) DarkColorScheme else LightColorScheme,
        typography = LocalVaultTypography,
        content = content
    )
}
