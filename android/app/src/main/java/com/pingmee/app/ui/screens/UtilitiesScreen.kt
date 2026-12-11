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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pingmee.app.R

private data class Entry(val route: String, val label: Int, val caption: Int, val icon: Int, val tint: Long, val ink: Long)
private val entries = listOf(
    Entry("todos", R.string.pm_todo_list, R.string.pm_utility_todo_caption, R.drawable.pm_nav_todos, 0xFFEEDCF9, 0xFF643092),
    Entry("notes", R.string.pm_notes_module, R.string.pm_utility_notes_caption, R.drawable.pm_nav_notes, 0xFFFFEAC8, 0xFF805421),
    Entry("expenses", R.string.pm_exp_title, R.string.pm_utility_expenses_caption, R.drawable.pm_nav_expenses, 0xFFDDE8FB, 0xFF3D5F9E),
    Entry("habits", R.string.pm_habits_title, R.string.pm_utility_habits_caption, R.drawable.pm_nav_habits, 0xFFFBE4EF, 0xFF92394D),
    Entry("focus", R.string.pm_focus_title, R.string.pm_utility_focus_caption, R.drawable.pm_nav_focus, 0xFFE5E9FB, 0xFF4F4990)
)

@Composable
internal fun UtilitiesScreen(dark: Boolean, close: () -> Unit, open: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(
        Modifier.fillMaxWidth().testTag("pingmee:utilities:dialog").verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 2.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PingMeePageHeading(stringResource(R.string.pm_utility_home), Modifier.weight(1f))
            IconButton(onClick = close, modifier = Modifier.testTag("pingmee:utilities:close")) {
                Icon(painterResource(R.drawable.pm_profile_close), stringResource(R.string.pm_close), tint = colors.onSurfaceVariant)
            }
        }
        entries.forEach { entry ->
            OutlinedCard(
                onClick = { open(entry.route) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 65.dp).testTag("pingmee:utility:${entry.route}"),
                shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, colors.outlineVariant),
                colors = CardDefaults.outlinedCardColors(containerColor = colors.surface, contentColor = colors.onSurface)
            ) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    val tint = Color(entry.tint)
                    Box(Modifier.size(38.dp).background(if (dark) tint.copy(alpha = .2f) else tint, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center) {
                        Icon(painterResource(entry.icon), null, Modifier.size(21.dp), tint = if (dark) tint else Color(entry.ink))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(entry.label), style = MaterialTheme.typography.titleSmall, fontFamily = homeTitle)
                        Text(stringResource(entry.caption), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(painterResource(R.drawable.pm_home_chevron), null,
                        Modifier.size(16.dp).graphicsLayer { scaleX = if (rtl) -1f else 1f }, tint = colors.primary)
                }
            }
        }
    }
}
