package com.zenkit.documents.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zenkit.common.designsystem.ZenKitTheme
import com.zenkit.documents.domain.DocumentKind

/**
 * 文档应用的调色板：以 ZenKit 共享色为基底，补充 tonal 背景、层次表面、柔和强调色与状态色。
 * 浅色 / 深色使用同一组语义字段，界面只引用语义名，不直接写色值。
 */
data class DocumentsPalette(
    val isDark: Boolean,
    /** 页面基础底色 */
    val background: Color,
    /** 页面顶部浅色晕染起始色 */
    val backgroundTop: Color,
    /** 卡片 / 列表行表面 */
    val surface: Color,
    /** 内凹表面：搜索框、未选中胶囊、次级按钮 */
    val surfaceAlt: Color,
    /** 抬升表面：顶部圆钮、底部操作条、弹层 */
    val surfaceHigh: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    /** 用作文字 / 图标前景时的强调色，浅色下比 accent 更深以满足对比度 */
    val accentText: Color,
    /** 品牌渐变终止色 */
    val accentDeep: Color,
    val onAccent: Color,
    val accentSoft: Color,
    /** 柔和强调渐变终止色 */
    val accentSoftEnd: Color,
    val onAccentSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val onDangerSoft: Color,
    val hairline: Color,
    val scrim: Color,
    /** 进度 / 占位轨道 */
    val track: Color,
    /** 轻提示底色与文字 */
    val snackbar: Color,
    val onSnackbar: Color,
    /** 轻提示操作按钮文字色 */
    val snackbarAction: Color,
) {
    val body: Color get() = if (isDark) text.copy(alpha = 0.78f) else text.copy(alpha = 0.72f)
}

fun lightDocumentsPalette(): DocumentsPalette = DocumentsPalette(
    isDark = false,
    background = Color(0xFFF4F6FA),
    backgroundTop = Color(0xFFEAF1FF),
    surface = Color(0xFFFFFFFF),
    surfaceAlt = Color(0xFFEEF1F6),
    surfaceHigh = Color(0xFFFFFFFF),
    text = Color(0xFF15181E),
    muted = Color(0xFF6B7280),
    accent = Color(0xFF2B6BE6),
    accentText = Color(0xFF1F55C7),
    accentDeep = Color(0xFF1D4FC4),
    onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0xFFE7EFFF),
    accentSoftEnd = Color(0xFFD8E6FF),
    onAccentSoft = Color(0xFF2456C4),
    danger = Color(0xFFD23B3B),
    dangerSoft = Color(0xFFFDEBEB),
    onDangerSoft = Color(0xFFB3261E),
    hairline = Color(0x12000000),
    scrim = Color(0x66000000),
    track = Color(0xFFE6EAF0),
    snackbar = Color(0xFF1F232B),
    onSnackbar = Color(0xFFFFFFFF),
    snackbarAction = Color(0xFF7FA8FF),
)

fun darkDocumentsPalette(): DocumentsPalette = DocumentsPalette(
    isDark = true,
    background = Color(0xFF0D1117),
    backgroundTop = Color(0xFF101826),
    surface = Color(0xFF171C24),
    surfaceAlt = Color(0xFF222936),
    surfaceHigh = Color(0xFF1C232E),
    text = Color(0xFFF2F4F8),
    muted = Color(0xFF98A2B3),
    accent = Color(0xFF5B8DFF),
    accentText = Color(0xFF8FB2FF),
    accentDeep = Color(0xFF3D72F0),
    onAccent = Color(0xFF07142E),
    accentSoft = Color(0xFF1A2A47),
    accentSoftEnd = Color(0xFF15213A),
    onAccentSoft = Color(0xFF9DBBFF),
    danger = Color(0xFFFF6B61),
    dangerSoft = Color(0xFF3A2220),
    onDangerSoft = Color(0xFFFFA199),
    hairline = Color(0x1AFFFFFF),
    scrim = Color(0x99000000),
    track = Color(0xFF242B36),
    snackbar = Color(0xFFE9EAEC),
    onSnackbar = Color(0xFF17181A),
    snackbarAction = Color(0xFF2456C4),
)

val LocalDocumentsPalette = staticCompositionLocalOf { lightDocumentsPalette() }

object DocumentsShapes {
    val Pill = RoundedCornerShape(50)
    val Panel = RoundedCornerShape(28.dp)
    val Card = RoundedCornerShape(24.dp)
    val Row = RoundedCornerShape(20.dp)
    val Badge = RoundedCornerShape(15.dp)
    val Inner = RoundedCornerShape(14.dp)
    val Sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
}

/** 每种文档类型对应的徽标底色与前景色。 */
data class KindTone(
    val background: Color,
    val foreground: Color,
)

fun kindTone(kind: DocumentKind, palette: DocumentsPalette): KindTone = if (palette.isDark) {
    when (kind) {
        DocumentKind.PDF -> KindTone(Color(0xFF3E2220), Color(0xFFFF8A7A))
        DocumentKind.WORD -> KindTone(Color(0xFF1E3147), Color(0xFF7BB8FF))
        DocumentKind.TEXT -> KindTone(Color(0xFF2E3138), Color(0xFFB4BAC6))
        DocumentKind.MARKDOWN -> KindTone(Color(0xFF2B2547), Color(0xFFB3A2FF))
        DocumentKind.OTHER -> KindTone(Color(0xFF1C3A2B), Color(0xFF6FD69B))
        DocumentKind.IMAGE -> KindTone(Color(0xFF2F2A1C), Color(0xFFE6C86E))
    }
} else {
    when (kind) {
        DocumentKind.PDF -> KindTone(Color(0xFFFDE3E1), Color(0xFFC0392B))
        DocumentKind.WORD -> KindTone(Color(0xFFDCE9FB), Color(0xFF1F5CA5))
        DocumentKind.TEXT -> KindTone(Color(0xFFE8EAEE), Color(0xFF4B5563))
        DocumentKind.MARKDOWN -> KindTone(Color(0xFFE7E1FB), Color(0xFF5B3FBF))
        DocumentKind.OTHER -> KindTone(Color(0xFFE1F1E6), Color(0xFF1F7A4C))
        DocumentKind.IMAGE -> KindTone(Color(0xFFF6EFD9), Color(0xFF8A6A12))
    }
}

private fun DocumentsPalette.toColorScheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = accentSoft,
        onPrimaryContainer = onAccentSoft,
        secondary = accent,
        onSecondary = onAccent,
        secondaryContainer = accentSoft,
        onSecondaryContainer = onAccentSoft,
        tertiary = accentDeep,
        onTertiary = onAccent,
        background = background,
        onBackground = text,
        surface = surface,
        onSurface = text,
        surfaceVariant = surfaceAlt,
        onSurfaceVariant = body,
        surfaceTint = Color.Transparent,
        surfaceContainerLowest = if (isDark) background else surfaceHigh,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surfaceHigh,
        surfaceContainerHighest = surfaceHigh,
        outline = muted,
        outlineVariant = hairline,
        error = danger,
        onError = if (isDark) Color(0xFF3A0B09) else Color.White,
        errorContainer = dangerSoft,
        onErrorContainer = onDangerSoft,
        scrim = scrim,
        inverseSurface = snackbar,
        inverseOnSurface = onSnackbar,
        inversePrimary = accent,
    )
}

private val DocumentsTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 30.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 21.sp,
        lineHeight = 27.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 17.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp,
    ),
    titleSmall = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyLarge = TextStyle(
        fontSize = 16.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp,
    ),
)

@Composable
fun DocumentsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    ZenKitTheme(darkTheme = darkTheme) {
        val palette = if (darkTheme) darkDocumentsPalette() else lightDocumentsPalette()
        MaterialTheme(
            colorScheme = palette.toColorScheme(),
            typography = DocumentsTypography,
        ) {
            CompositionLocalProvider(
                LocalDocumentsPalette provides palette,
                content = content,
            )
        }
    }
}
