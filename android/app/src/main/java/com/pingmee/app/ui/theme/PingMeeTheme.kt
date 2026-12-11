package com.pingmee.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp

// Restore the original PingMee lavender/plum identity, without wallpaper colors.
private val Light = lightColorScheme(
    primary=Color(0xFF643092), onPrimary=Color.White,
    primaryContainer=Color(0xFFEDD9F8), onPrimaryContainer=Color(0xFF271234),
    secondary=Color(0xFF685578), onSecondary=Color.White,
    secondaryContainer=Color(0xFFF0DFF7), onSecondaryContainer=Color(0xFF382246),
    tertiary=Color(0xFF7C4F76), onTertiary=Color.White,
    tertiaryContainer=Color(0xFFF8DBF0), onTertiaryContainer=Color(0xFF351532),
    background=Color(0xFFF8F0FB), onBackground=Color(0xFF271234),
    surface=Color(0xFFFFF9FF), onSurface=Color(0xFF271234),
    surfaceVariant=Color(0xFFF2E6F7), onSurfaceVariant=Color(0xFF685578),
    surfaceContainer=Color(0xFFF3E8FB), surfaceContainerLow=Color(0xFFFAF4FD),
    surfaceContainerHigh=Color(0xFFEEE0F4), outline=Color(0xFF897392),
    outlineVariant=Color(0xFFE9DFEE), surfaceTint=Color(0xFF643092)
)
private val Dark = darkColorScheme(
    primary=Color(0xFFECBFFF), onPrimary=Color(0xFF271234),
    primaryContainer=Color(0xFF503261), onPrimaryContainer=Color(0xFFFFF5FF),
    secondary=Color(0xFFCCB8D7), onSecondary=Color(0xFF362540),
    secondaryContainer=Color(0xFF493450), onSecondaryContainer=Color(0xFFFFF5FF),
    tertiary=Color(0xFFF7BFE9), onTertiary=Color(0xFF42203F),
    tertiaryContainer=Color(0xFF54304D), onTertiaryContainer=Color(0xFFFFE9F9),
    background=Color(0xFF1D1425), onBackground=Color(0xFFFFF5FF),
    surface=Color(0xFF302039), onSurface=Color(0xFFFFF5FF),
    surfaceVariant=Color(0xFF493450), onSurfaceVariant=Color(0xFFCCB8D7),
    surfaceContainer=Color(0xFF302039), surfaceContainerLow=Color(0xFF25172E),
    surfaceContainerHigh=Color(0xFF493450), outline=Color(0xFFAB94B6),
    outlineVariant=Color(0xFF594262), surfaceTint=Color(0xFFECBFFF)
)

internal fun pingMeeColors(dark: Boolean) = if (dark) Dark else Light

// Georgia is the HTML reference. Android's system serif avoids shipping a proprietary font
// and continues to obtain platform fallback glyphs for localized scripts.
internal val PingMeeDisplayFont = FontFamily.Serif
internal fun TextStyle.scaleCardText(scale: Float) = copy(
    fontSize = if (fontSize.isSp) (fontSize.value * scale).sp else fontSize,
    lineHeight = if (lineHeight.isSp) (lineHeight.value * scale).sp else lineHeight,
)
private fun TextStyle.reviewSerif(scale: Float = 1.08f) =
    copy(fontFamily = PingMeeDisplayFont).scaleCardText(scale)

internal fun Typography.forCards(scale: Float) = copy(
    titleLarge = titleLarge.scaleCardText(scale),
    titleMedium = titleMedium.scaleCardText(scale),
    titleSmall = titleSmall.scaleCardText(scale),
    bodyLarge = bodyLarge.scaleCardText(scale),
    bodyMedium = bodyMedium.scaleCardText(scale),
    bodySmall = bodySmall.scaleCardText(scale),
    labelLarge = labelLarge.scaleCardText(scale),
    labelMedium = labelMedium.scaleCardText(scale),
    labelSmall = labelSmall.scaleCardText(scale)
)
private val PingMeeTypography = Typography().let { t ->
    t.copy(
        displayLarge=t.displayLarge.reviewSerif(), displayMedium=t.displayMedium.reviewSerif(),
        displaySmall=t.displaySmall.reviewSerif(), headlineLarge=t.headlineLarge.reviewSerif(),
        headlineMedium=t.headlineMedium.reviewSerif(), headlineSmall=t.headlineSmall.reviewSerif(),
        titleLarge=t.titleLarge.reviewSerif(), titleMedium=t.titleMedium.reviewSerif(),
        titleSmall=t.titleSmall.reviewSerif(), bodyLarge=t.bodyLarge.reviewSerif(1.12f),
        bodyMedium=t.bodyMedium.reviewSerif(1.12f), bodySmall=t.bodySmall.reviewSerif(1.12f),
        labelLarge=t.labelLarge.reviewSerif(1.12f), labelMedium=t.labelMedium.reviewSerif(1.12f),
        labelSmall=t.labelSmall.reviewSerif(1.12f)
    )
}
@Composable fun PingMeeTheme(dark:Boolean,content:@Composable ()->Unit){
    MaterialTheme(colorScheme=pingMeeColors(dark),typography=PingMeeTypography,content=content)
}
