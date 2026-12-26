package com.pingmee.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.pingmee.app.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// White text and icons need a dark background in both themes.
internal val Plum = Color(0xFF47206B)
internal val AccentPurple = Color(0xFF6B3FA0)
internal val Lavender = Color(0xFFF1EAFA)
internal val ActionGradient = Brush.horizontalGradient(listOf(Plum, AccentPurple))

private val Light = lightColorScheme(
    surfaceContainer = Color(0xFFF4EFF8),
    surfaceContainerLow = Color(0xFFFDFBFF),
    surfaceContainerHighest = Color(0xFFEAE1F4),
    secondaryContainer = Lavender,
    onSecondaryContainer = Plum,
    tertiaryContainer = Color(0xFFFFF0DB),
    onTertiaryContainer = Color(0xFF864C17),
    primary = Plum,
    onPrimary = Color.White,
    primaryContainer = Lavender,
    onPrimaryContainer = Plum,
    secondary = AccentPurple,
    onSecondary = Color.White,
    background = Color(0xFFF9F5FF),
    onBackground = Color(0xFF251D30),
    surface = Color.White,
    onSurface = Color(0xFF251D30),
    surfaceVariant = Color(0xFFF1EDF6),
    onSurfaceVariant = Color(0xFF655D70),
    outline = Color(0xFF81778C),
    outlineVariant = Color(0xFFE5DFED),
    error = Color(0xFFAB3048),
    onError = Color.White,
    errorContainer = Color(0xFFFFDADE),
    onErrorContainer = Color(0xFF400012),
)
private val Dark = darkColorScheme(
    surfaceContainer = Color(0xFF261F34),
    surfaceContainerLow = Color(0xFF201A2C),
    surfaceContainerHighest = Color(0xFF322942),
    secondaryContainer = Color(0xFF3E295E),
    onSecondaryContainer = Color(0xFFE9DAFF),
    tertiaryContainer = Color(0xFF443323),
    onTertiaryContainer = Color(0xFFFFD090),
    primary = Color(0xFFD7C2FF),
    onPrimary = Color(0xFF2A1645),
    primaryContainer = Color(0xFF3D235C),
    onPrimaryContainer = Color(0xFFEBDFFF),
    secondary = Color(0xFFB995FF),
    onSecondary = Color(0xFF2A1645),
    background = Color(0xFF16121F),
    onBackground = Color(0xFFF5F0FF),
    surface = Color(0xFF221D2E),
    onSurface = Color(0xFFF5F0FF),
    surfaceVariant = Color(0xFF322942),
    onSurfaceVariant = Color(0xFFC8BED8),
    outlineVariant = Color(0xFF453A57),
    error = Color(0xFFFFB4C5),
    onError = Color(0xFF3E0515),
    errorContainer = Color(0xFF5E1B2B),
    onErrorContainer = Color(0xFFFFD9E1),
)
private val Tinos = FontFamily(
    Font(R.font.tinos_regular),
    Font(R.font.tinos_bold, FontWeight.Bold),
)

private val AppTypography = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontFamily = Tinos),
        displayMedium = displayMedium.copy(fontFamily = Tinos),
        displaySmall = displaySmall.copy(fontFamily = Tinos),
        headlineLarge = headlineLarge.copy(fontFamily = Tinos, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
        headlineMedium = headlineMedium.copy(fontFamily = Tinos, fontWeight = FontWeight.Bold),
        headlineSmall = headlineSmall.copy(fontFamily = Tinos, fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 23.sp),
        titleSmall = titleSmall.copy(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold),
        bodySmall = bodySmall.copy(fontSize = 14.sp, lineHeight = 20.sp),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

@Composable
fun PingMeeTheme(dark: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        typography = AppTypography,
        shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp)),
        content = content,
    )
}

@Composable
internal fun PingMeeBrandBar(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    centered: Boolean = false,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (centered && onBack == null) Arrangement.Center else Arrangement.spacedBy(8.dp),
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                CatalogIcon(
                    PingMeeIcons.ArrowBack,
                    contentDescription = stringResource(R.string.auth_back),
                    tint = colors.onBackground,
                )
            }
        }
        Row(
            modifier = if (centered && onBack == null) Modifier else Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                color = colors.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!(centered && onBack == null)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                content = trailing,
            )
        }
    }
}

@Composable
internal fun PingMeeGradientPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val gradient = if (!enabled) {
        Brush.horizontalGradient(
            listOf(
                colors.onSurface.copy(alpha = 0.14f),
                colors.onSurface.copy(alpha = 0.14f),
            ),
        )
    } else ActionGradient
    val contentColor = if (enabled) Color.White else colors.onSurface.copy(alpha = 0.38f)
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(999.dp),
        color = if (enabled) Plum else Color.Transparent,
        shadowElevation = if (enabled) 3.dp else 0.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .background(gradient, RoundedCornerShape(999.dp))
                .padding(horizontal = 20.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                leadingContent?.invoke()
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun PingMeeSoftPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    outlined: Boolean = false,
    leadingContent: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(999.dp),
        color = if (outlined) colors.surface else colors.secondaryContainer.copy(alpha = if (enabled) 0.9f else 0.45f),
        contentColor = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f),
        border = if (outlined) androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant) else null,
        shadowElevation = if (enabled && !outlined) 1.dp else 0.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (leadingContent != null) {
                leadingContent()
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun PingMeeChevron(modifier: Modifier = Modifier) {
    CatalogIcon(
        PingMeeIcons.KeyboardArrowRight,
        contentDescription = null,
        modifier = modifier.size(18.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

internal val PingMeeTabs = listOf(
    "Home" to R.string.nav_home,
    "Tasks" to R.string.nav_tasks,
    "Planner" to R.string.nav_planner,
    "Occasions" to R.string.nav_events,
)

@Composable
internal fun PingMeeBottomBar(
    activeTab: String?,
    onSelectTab: (String) -> Unit,
) {
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
            PingMeeTabs.forEach { (name, label) ->
                val active = activeTab == name
                NavigationBarItem(
                    modifier = Modifier.testTag("nav_tab_${name.lowercase()}"),
                    selected = active,
                    onClick = { onSelectTab(name) },
                    icon = {
                        CatalogIcon(PingMeeIcons.navigationAction(name), null, Modifier.size(24.dp))
                    },
                    colors = NavigationBarItemDefaults.colors(
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    label = {
                        Text(
                            stringResource(label),
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
    }
}

/** All surfaces resolve a semantic key through the same replaceable catalog. */
@Composable
internal fun Glyph(
    name: String,
    modifier: Modifier = Modifier.size(24.dp),
    color: Color = MaterialTheme.colorScheme.primary,
) {
    CatalogIcon(PingMeeIcons.action(name), null, modifier, color)
}

@Composable
internal fun Art(name: String) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    val (background, ink) = when (PingMeeIcons.glyph(name)) {
        "Health" -> if (dark) Color(0xFF233E35) to Color(0xFF90DFB9) else Color(0xFFE3F5ED) to Color(0xFF24705A)
        "Work" -> if (dark) Color(0xFF27384C) to Color(0xFFB4D4FF) else Color(0xFFE5EDF9) to Color(0xFF355886)
        "Birthday", "Anniversary" -> if (dark) Color(0xFF4A2D42) to Color(0xFFFFB9DE) else Color(0xFFF7E5EF) to Color(0xFF923F68)
        "Fitness", "Wallet" -> colors.tertiaryContainer to colors.onTertiaryContainer
        else -> colors.primaryContainer to colors.onPrimaryContainer
    }
    Box(
        Modifier.size(44.dp).background(background, RoundedCornerShape(13.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(name, modifier = Modifier.size(if (name.startsWith(ReminderIconKeys.PREFIX)) 36.dp else 24.dp), color = ink)
    }
}
