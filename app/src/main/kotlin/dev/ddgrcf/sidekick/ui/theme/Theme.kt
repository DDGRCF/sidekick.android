package dev.ddgrcf.sidekick.ui.theme

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class ThemeMode(val key: String, private val labelId: Int) {
    SYSTEM("system", R.string.docklet_follow_system),
    DARK("dark", R.string.docklet_dark),
    LIGHT("light", R.string.docklet_light);

    val label: String get() = tr(labelId)


    companion object {
        fun fromKey(key: String): ThemeMode = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

@Immutable
data class SidekickExtendedColors(
    val isDark: Boolean,
    val hairline: Color,
    val runningDot: Color,
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val userBubble: Color,
    val onUserBubble: Color,
    val userBubbleBorder: Color,
    val codeBg: Color,
    val codeHeaderBg: Color,
    val codeBorder: Color,
    val codeText: Color,
    val terminalBg: Color,
    val terminalFg: Color,
    val terminalBorder: Color,
    val keycapBg: Color,
    val keycapBorder: Color,
    val keycapText: Color,
    val keycapDangerBg: Color,
    val keycapDangerText: Color,
)

// 主操作和选中项共用靛蓝，正文与普通图标保持中性。
private val IndigoOnDark = Color(0xFFB8C6FF)
private val IndigoOnLight = Color(0xFF404D83)
private val IndigoContainerDark = Color(0xFF292E43)
private val IndigoContainerLight = Color(0xFFE9EBF5)
private val OnIndigoDark = Color(0xFF192044)

private val DarkExtendedColors = SidekickExtendedColors(
    isDark = true,
    hairline = Color(0xFF303136),
    runningDot = Color(0xFF72CDA1),
    success = IndigoOnDark,
    successContainer = IndigoContainerDark,
    onSuccessContainer = IndigoOnDark,
    warning = Color(0xFFF3BE78),
    warningContainer = Color(0xFF412D18),
    onWarningContainer = Color(0xFFFFDCAC),
    userBubble = Color(0xFF252629),
    onUserBubble = Color(0xFFF0F0EE),
    userBubbleBorder = Color(0xFF303136),
    codeBg = Color(0xFF252629),
    codeHeaderBg = Color(0xFF202125),
    codeBorder = Color(0xFF303136),
    codeText = Color(0xFFF0F0EE),
    terminalBg = Color(0xFF111214),
    terminalFg = Color(0xFFF0F0EE),
    terminalBorder = Color(0xFF303136),
    keycapBg = Color(0xFF202125),
    keycapBorder = Color(0xFF34353B),
    keycapText = Color(0xFFE2E2E1),
    keycapDangerBg = Color(0xFF472925),
    keycapDangerText = Color(0xFFFFBBB3),
)

private val LightExtendedColors = SidekickExtendedColors(
    isDark = false,
    hairline = Color(0xFFE6E4DE),
    runningDot = Color(0xFF388464),
    success = IndigoOnLight,
    successContainer = IndigoContainerLight,
    onSuccessContainer = IndigoOnLight,
    warning = Color(0xFF94520B),
    warningContainer = Color(0xFFFFF0D8),
    onWarningContainer = Color(0xFF754008),
    userBubble = Color(0xFFF1F0EC),
    onUserBubble = Color(0xFF1D1E22),
    userBubbleBorder = Color(0xFFE6E4DE),
    codeBg = Color(0xFFF1F0EC),
    codeHeaderBg = Color(0xFFEBEAE6),
    codeBorder = Color(0xFFE6E4DE),
    codeText = Color(0xFF1D1E22),
    terminalBg = Color(0xFF111214),
    terminalFg = Color(0xFFF0F0EE),
    terminalBorder = Color(0xFFC5C4BF),
    keycapBg = Color(0xFFF1F0EC),
    keycapBorder = Color(0xFFDAD9D5),
    keycapText = Color(0xFF28292B),
    keycapDangerBg = Color(0xFFFAE7E3),
    keycapDangerText = Color(0xFF92392C),
)

val LocalSidekickColors = staticCompositionLocalOf { DarkExtendedColors }

object SidekickThemeExtras {
    val colors: SidekickExtendedColors
        @Composable get() = LocalSidekickColors.current
}

// 终端和投屏工具栏始终使用深色背景。
internal val DarkColorScheme = darkColorScheme(
    primary = IndigoOnDark,
    onPrimary = OnIndigoDark,
    primaryContainer = IndigoContainerDark,
    onPrimaryContainer = IndigoOnDark,
    secondary = IndigoOnDark,
    onSecondary = OnIndigoDark,
    secondaryContainer = IndigoContainerDark,
    onSecondaryContainer = IndigoOnDark,
    tertiary = Color(0xFFE6BB89),
    onTertiary = Color(0xFF40270C),
    tertiaryContainer = Color(0xFF50371B),
    onTertiaryContainer = Color(0xFFFFE1BC),
    inverseSurface = Color(0xFFF0F0EE),
    inverseOnSurface = Color(0xFF1D1E22),
    inversePrimary = IndigoOnLight,
    background = Color(0xFF131416),
    onBackground = Color(0xFFF0F0EE),
    surface = Color(0xFF1C1D21),
    onSurface = Color(0xFFF0F0EE),
    surfaceVariant = Color(0xFF252629),
    onSurfaceVariant = Color(0xFFB2B3BB),
    surfaceContainerLowest = Color(0xFF101113),
    surfaceContainerLow = Color(0xFF252629),
    surfaceContainer = Color(0xFF28292D),
    surfaceContainerHigh = Color(0xFF2C2D32),
    surfaceContainerHighest = Color(0xFF333439),
    outline = Color(0xFF888991),
    outlineVariant = Color(0xFF303136),
    error = Color(0xFFFFA59C),
    onError = Color(0xFF491610),
    errorContainer = Color(0xFF472925),
    onErrorContainer = Color(0xFFFFBBB3),
)

private val LightColorScheme = lightColorScheme(
    primary = IndigoOnLight,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = IndigoContainerLight,
    onPrimaryContainer = IndigoOnLight,
    secondary = IndigoOnLight,
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = IndigoContainerLight,
    onSecondaryContainer = IndigoOnLight,
    tertiary = Color(0xFF805523),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFEDD8),
    onTertiaryContainer = Color(0xFF583710),
    inverseSurface = Color(0xFF252629),
    inverseOnSurface = Color(0xFFF0F0EE),
    inversePrimary = IndigoOnDark,
    background = Color(0xFFFBFAF7),
    onBackground = Color(0xFF1D1E22),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1D1E22),
    surfaceVariant = Color(0xFFF1F0EC),
    onSurfaceVariant = Color(0xFF64656B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F0EC),
    surfaceContainer = Color(0xFFECEBE7),
    surfaceContainerHigh = Color(0xFFE7E6E2),
    surfaceContainerHighest = Color(0xFFE1E0DC),
    outline = Color(0xFF828388),
    outlineVariant = Color(0xFFE6E4DE),
    error = Color(0xFFB63C34),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFAE7E3),
    onErrorContainer = Color(0xFF92392C),
)

private val SidekickTypography = Typography(
    headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)

private val SidekickShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun SidekickTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalSidekickColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SidekickTypography,
            shapes = SidekickShapes,
            content = content,
        )
    }
}
