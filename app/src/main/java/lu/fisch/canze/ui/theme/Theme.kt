package lu.fisch.canze.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class CanzeExtendedColors(
    val borderSubtle: Color,
    val textMuted: Color,
    val charge: Color,
    val chargeDim: Color,
    val ok: Color,
    val okDim: Color,
    val warn: Color,
    val warnDim: Color,
    val critical: Color,
    val criticalDim: Color,
    val isDark: Boolean
)

val LocalCanzeColors = staticCompositionLocalOf {
    CanzeExtendedColors(
        borderSubtle = DarkBorderSubtle,
        textMuted = DarkTextMuted,
        charge = StatusChargeBlue,
        chargeDim = StatusChargeBlueDim,
        ok = StatusRegenGreen,
        okDim = StatusRegenGreenDim,
        warn = StatusWarnAmber,
        warnDim = StatusWarnAmberDim,
        critical = StatusCriticalRed,
        criticalDim = StatusCriticalRedDim,
        isDark = true
    )
}

private val CanzeDarkColorScheme = darkColorScheme(
    primary = StatusChargeBlue,
    onPrimary = Color.White,
    primaryContainer = StatusChargeBlueDim,
    onPrimaryContainer = DarkTextPrimary,
    secondary = StatusRegenGreen,
    onSecondary = Color(0xFF06210E),
    background = DarkBgCanvas,
    onBackground = DarkTextPrimary,
    surface = DarkSurfaceCard,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceElevated,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkBorderSubtle,
    error = StatusCriticalRed,
    onError = Color.White,
    errorContainer = StatusCriticalRedDim,
    onErrorContainer = DarkTextPrimary
)

private val CanzeLightColorScheme = lightColorScheme(
    primary = Color(0xFF1D4ED8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF15803D),
    onSecondary = Color.White,
    background = LightBgCanvas,
    onBackground = LightTextPrimary,
    surface = LightSurfaceCard,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceElevated,
    onSurfaceVariant = LightTextSecondary,
    outline = LightBorderSubtle,
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

@Composable
fun CanzeTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val extended = if (darkTheme) {
        CanzeExtendedColors(
            borderSubtle = DarkBorderSubtle,
            textMuted = DarkTextMuted,
            charge = StatusChargeBlue,
            chargeDim = StatusChargeBlueDim,
            ok = StatusRegenGreen,
            okDim = StatusRegenGreenDim,
            warn = StatusWarnAmber,
            warnDim = StatusWarnAmberDim,
            critical = StatusCriticalRed,
            criticalDim = StatusCriticalRedDim,
            isDark = true
        )
    } else {
        CanzeExtendedColors(
            borderSubtle = LightBorderSubtle,
            textMuted = LightTextMuted,
            charge = Color(0xFF1D4ED8),
            chargeDim = Color(0xFFDBEAFE),
            ok = Color(0xFF15803D),
            okDim = Color(0xFFDCFCE7),
            warn = Color(0xFFB45309),
            warnDim = Color(0xFFFEF3C7),
            critical = Color(0xFFDC2626),
            criticalDim = Color(0xFFFEE2E2),
            isDark = false
        )
    }

    CompositionLocalProvider(LocalCanzeColors provides extended) {
        MaterialTheme(
            colorScheme = if (darkTheme) CanzeDarkColorScheme else CanzeLightColorScheme,
            typography = CanzeTypography,
            content = content
        )
    }
}

object CanzeTokens {
    val colors: CanzeExtendedColors
        @Composable get() = LocalCanzeColors.current
}
