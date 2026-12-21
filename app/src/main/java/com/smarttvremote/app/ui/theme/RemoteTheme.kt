package com.smarttvremote.app.ui.theme

import android.app.Activity
import android.graphics.drawable.ColorDrawable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.smarttvremote.app.R

/**
 * SF Pro is Apple's system font and isn't redistributable on Android, so the
 * app uses Inter — the closest open metric-compatible sans — as the fallback.
 */
@OptIn(ExperimentalTextApi::class)
private fun inter(weight: FontWeight): Font = Font(
    resId = R.font.inter_variable,
    weight = weight,
    variationSettings = FontVariation.Settings(
        FontVariation.Setting("wght", weight.weight.toFloat()),
        FontVariation.Setting("opsz", 24f),
    ),
)

private val Inter = FontFamily(
    inter(FontWeight.Normal),
    inter(FontWeight.Medium),
    inter(FontWeight.SemiBold),
    inter(FontWeight.Bold),
)

// Reference look: soft white canvas, light-grey surfaces, pale-blue highlights,
// periwinkle accent, soft pink power key and a calm green for live status.
private val LightColors = lightColorScheme(
    primary = Color(0xFF5A6FD8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE3FB),
    onPrimaryContainer = Color(0xFF33469C),
    secondary = Color(0xFFA56A18),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFCEFD8),
    onSecondaryContainer = Color(0xFF3A2400),
    tertiary = Color(0xFF34A36B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD9F2E3),
    onTertiaryContainer = Color(0xFF0A3A20),
    background = Color(0xFFF8F9FC),
    onBackground = Color(0xFF1B1D24),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1B1D24),
    surfaceVariant = Color(0xFFECEEF5),
    onSurfaceVariant = Color(0xFF7B8191),
    outline = Color(0xFFC3C8D4),
    outlineVariant = Color(0xFFE7EAF0),
    error = Color(0xFFE0525C),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFBE3E4),
    onErrorContainer = Color(0xFF4A0D16),
    inverseSurface = Color(0xFF1E212A),
    inverseOnSurface = Color(0xFFF7F8FB),
    inversePrimary = Color(0xFFB7C2FF),
)

// Reference look in dark mode on true AMOLED black.
private val DarkColors = darkColorScheme(
    primary = Color(0xFFB3BFFF),
    onPrimary = Color(0xFF111735),
    primaryContainer = Color(0xFF232B52),
    onPrimaryContainer = Color(0xFFDEE4FF),
    secondary = Color(0xFFF0B45E),
    onSecondary = Color(0xFF3A2400),
    secondaryContainer = Color(0xFF47320F),
    onSecondaryContainer = Color(0xFFFFE3BE),
    tertiary = Color(0xFF5FD08E),
    onTertiary = Color(0xFF063A21),
    tertiaryContainer = Color(0xFF103A27),
    onTertiaryContainer = Color(0xFFC4F5D9),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF4F5F8),
    surface = Color(0xFF0E1014),
    onSurface = Color(0xFFF4F5F8),
    surfaceVariant = Color(0xFF1A1D24),
    onSurfaceVariant = Color(0xFF959BAA),
    outline = Color(0xFF343946),
    outlineVariant = Color(0xFF20242E),
    error = Color(0xFFFF8A92),
    onError = Color(0xFF3D0712),
    errorContainer = Color(0xFF4A1620),
    onErrorContainer = Color(0xFFFFD9DD),
    inverseSurface = Color(0xFFF4F5F8),
    inverseOnSurface = Color(0xFF171A21),
    inversePrimary = Color(0xFF4C5FD7),
)

private val RemoteTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Bold,
        fontSize = 44.sp,
        lineHeight = 50.sp,
        letterSpacing = (-1.0).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.6).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.1).sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1).sp,
    ),
    bodySmall = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = (-0.1).sp,
    ),
    labelMedium = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.7.sp,
    ),
)

private val RemoteShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
)

@Composable
fun RemoteTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    @Suppress("UNUSED_PARAMETER") material: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            // Keep the window itself on the same flat colour as the app so the
            // system bar strips and IME animations never show a gradient or a
            // mismatched light/dark flash.
            window.setBackgroundDrawable(ColorDrawable(colors.background.toArgb()))
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }
    MaterialTheme(
        colorScheme = colors,
        typography = RemoteTypography,
        shapes = RemoteShapes,
        content = content,
    )
}
