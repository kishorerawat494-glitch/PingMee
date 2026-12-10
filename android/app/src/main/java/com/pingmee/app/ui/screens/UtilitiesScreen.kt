package com.pingmee.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pingmee.app.R

private data class Entry(val route: String, val label: Int, val caption: Int, val icon: Int, val tint: Long)
private val entries = listOf(
    Entry("todos", R.string.pm_todo_list, R.string.pm_utility_todo_caption, R.drawable.pm_nav_todos, 0xFFD4B1F4),
    Entry("notes", R.string.pm_notes_module, R.string.pm_utility_notes_caption, R.drawable.pm_nav_notes, 0xFFFFCC83),
    Entry("expenses", R.string.pm_exp_title, R.string.pm_utility_expenses_caption, R.drawable.pm_nav_expenses, 0xFFADEBCF),
    Entry("habits", R.string.pm_habits_title, R.string.pm_utility_habits_caption, R.drawable.pm_nav_habits, 0xFFFFB3C4),
    Entry("focus", R.string.pm_focus_title, R.string.pm_utility_focus_caption, R.drawable.pm_nav_focus, 0xFFBBBCFF)
)

@Composable
internal fun UtilitiesScreen(dark: Boolean, close: () -> Unit, open: (String) -> Unit) {
    val palette = pingMeePalette(dark)
    Surface(
        modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().testTag("pingmee:utilities:dialog"),
        shape = RoundedCornerShape(26.dp), color = palette.top, contentColor = palette.ink,
        border = BorderStroke(1.dp, palette.violet.copy(alpha = .23f))
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.pm_utility_home), Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineMedium, fontFamily = homeTitle)
                IconButton(onClick = close, modifier = Modifier.testTag("pingmee:utilities:close")) {
                    Icon(painterResource(R.drawable.pm_profile_close), stringResource(R.string.pm_close), tint = palette.quiet)
                }
            }
            BoxWithConstraints {
                val singleColumn = maxWidth < 270.dp || LocalDensity.current.fontScale > 1.3f
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (singleColumn) {
                        entries.forEach { UtilityTile(it, palette, horizontal = true, modifier = Modifier.fillMaxWidth(), onOpen = open) }
                    } else {
                        entries.take(4).chunked(2).forEach { pair ->
                            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                pair.forEach { UtilityTile(it, palette, horizontal = false,
                                    modifier = Modifier.weight(1f).fillMaxHeight(), onOpen = open) }
                            }
                        }
                        UtilityTile(entries.last(), palette, horizontal = true, modifier = Modifier.fillMaxWidth(), onOpen = open)
                    }
                }
            }
        }
    }
}

@Composable
private fun UtilityTile(entry: Entry, palette: HomePalette, horizontal: Boolean, modifier: Modifier, onOpen: (String) -> Unit) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val title = stringResource(entry.label)
    val caption = stringResource(entry.caption)
    OutlinedCard(
        onClick = { onOpen(entry.route) },
        modifier = modifier.heightIn(min = if (horizontal) 70.dp else 122.dp).testTag("pingmee:utility:${entry.route}"),
        shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, palette.violet.copy(alpha = .31f)),
        colors = CardDefaults.outlinedCardColors(containerColor = palette.paper, contentColor = palette.ink)
    ) {
        if (horizontal) Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            UtilityBadge(entry)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontFamily = homeTitle)
                Text(caption, color = palette.quiet, style = MaterialTheme.typography.bodySmall)
            }
            UtilityArrow(rtl, palette.quiet)
        } else Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            UtilityBadge(entry)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontFamily = homeTitle)
                UtilityArrow(rtl, palette.quiet)
            }
            Text(caption, color = palette.quiet, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable private fun UtilityBadge(entry: Entry) {
    Box(Modifier.size(42.dp).background(Color(entry.tint), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center) {
        Icon(painterResource(entry.icon), null, Modifier.size(23.dp), tint = Color(0xFF21152E))
    }
}

@Composable private fun UtilityArrow(rtl: Boolean, tint: Color) {
    Icon(painterResource(R.drawable.pm_home_chevron), null,
        Modifier.size(17.dp).graphicsLayer { scaleX = if (rtl) -1f else 1f }, tint = tint)
}
