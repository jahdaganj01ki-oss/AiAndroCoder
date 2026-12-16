package ai.aiandrocoder.ui.theme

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

/**
 * Terminal-flavoured design system: near-black surfaces, one lime accent,
 * monospace accents for headings, labels and model ids. Dark is the primary
 * look; light mirrors it for daylight use.
 */
object AppColors {
    val Lime = Color(0xFFD6F542)
    val LimeDim = Color(0xFFB8E62E)
    val OnLime = Color(0xFF171A05)
    val BackgroundDark = Color(0xFF0D0D0B)
    val SurfaceDark = Color(0xFF161613)
    val PanelDark = Color(0xFF1E1E1A)
    val BorderDark = Color(0xFF2B2B24)
    val TextDark = Color(0xFFF2F2EC)
    val MutedDark = Color(0xFFA3A396)
    val ErrorDark = Color(0xFFFF7A6B)
    val BackgroundLight = Color(0xFFF6F6F0)
    val SurfaceLight = Color(0xFFFFFFFF)
    val PanelLight = Color(0xFFECECE2)
    val BorderLight = Color(0xFFD8D8C8)
    val TextLight = Color(0xFF14140F)
    val MutedLight = Color(0xFF5C5C50)
    val PrimaryLight = Color(0xFF5C7A00)
}

private val DarkScheme = darkColorScheme(
    primary = AppColors.Lime,
    onPrimary = AppColors.OnLime,
    primaryContainer = AppColors.PanelDark,
    onPrimaryContainer = AppColors.Lime,
    secondary = AppColors.LimeDim,
    onSecondary = AppColors.OnLime,
    background = AppColors.BackgroundDark,
    onBackground = AppColors.TextDark,
    surface = AppColors.SurfaceDark,
    onSurface = AppColors.TextDark,
    surfaceVariant = AppColors.PanelDark,
    onSurfaceVariant = AppColors.MutedDark,
    outline = AppColors.BorderDark,
    outlineVariant = AppColors.BorderDark,
    error = AppColors.ErrorDark,
    onError = AppColors.OnLime
)

private val LightScheme = lightColorScheme(
    primary = AppColors.PrimaryLight,
    onPrimary = Color.White,
    primaryContainer = AppColors.PanelLight,
    onPrimaryContainer = AppColors.PrimaryLight,
    secondary = AppColors.PrimaryLight,
    onSecondary = Color.White,
    background = AppColors.BackgroundLight,
    onBackground = AppColors.TextLight,
    surface = AppColors.SurfaceLight,
    onSurface = AppColors.TextLight,
    surfaceVariant = AppColors.PanelLight,
    onSurfaceVariant = AppColors.MutedLight,
    outline = AppColors.BorderLight,
    outlineVariant = AppColors.BorderLight
)

private val AppTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 27.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 19.sp
    ),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp
    )
)

@Composable
fun AiAndroCoderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkScheme else LightScheme,
        typography = AppTypography,
        content = content
    )
}
