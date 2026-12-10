package com.pingmee.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pingmee.app.R

private data class Entry(val route: String, val label: Int, val icon: Int)
private val entries = listOf(
    Entry("todos", R.string.pm_todo_list, R.drawable.pm_nav_todos),
    Entry("notes", R.string.pm_notes_module, R.drawable.pm_nav_notes),
    Entry("expenses", R.string.pm_exp_title, R.drawable.pm_nav_expenses),
    Entry("habits", R.string.pm_habits_title, R.drawable.pm_nav_habits),
    Entry("focus", R.string.pm_focus_title, R.drawable.pm_nav_focus)
)

@Composable internal fun UtilitiesScreen(open: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.pm_utility_home), style = MaterialTheme.typography.headlineMedium)
        entries.forEach { entry ->
            OutlinedCard(onClick = { open(entry.route) }, modifier = Modifier.testTag("pingmee:utility:${entry.route}")) {
                ListItem(headlineContent = { Text(stringResource(entry.label)) },
                    leadingContent = { Icon(painterResource(entry.icon), contentDescription = null) })
            }
        }
    }
}
