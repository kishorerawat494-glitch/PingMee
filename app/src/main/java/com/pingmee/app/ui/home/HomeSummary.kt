package com.pingmee.app.ui.home

import com.pingmee.app.ui.reminderLabel
import com.pingmee.app.ui.theme.Glyph
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.pingmee.app.R
import com.pingmee.app.data.Reminder
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun HomeHeader(name: String?, today: LocalDate, count: Int, settings: () -> Unit, inbox: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.pingmee_auth_mark), null, Modifier.size(36.dp))
        Text(androidx.compose.ui.res.stringResource(R.string.app_name), Modifier.weight(1f).padding(start = 8.dp),
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        IconButton(onClick = inbox) {
            BadgedBox(badge = { if (count > 0) Badge { Text(count.toString()) } }) {
                val inboxLabel = reminderLabel("Inbox")
                Icon(Icons.Default.Notifications, if (count > 0) "$inboxLabel · $count" else inboxLabel)
            }
        }
        FilledTonalIconButton(onClick = settings) { Icon(Icons.Default.Settings, androidx.compose.ui.res.stringResource(R.string.open_settings)) }
    }
    Spacer(Modifier.height(12.dp))
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    Text(today.format(DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEEMMMMd"), locale)),
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    val greeting = reminderLabel("Hello")
    Text(name?.takeIf { it.isNotBlank() }?.let { androidx.compose.ui.res.stringResource(R.string.pm_hello_named, it) } ?: greeting,
        Modifier.semantics { heading() },
        style = MaterialTheme.typography.headlineMedium, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeSummary(reminders: List<Reminder>, onSelect: (String) -> Unit) {
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val columns = if (config.fontScale > 1.15f || config.screenWidthDp < 350) 2 else 4
    val counts = listOf(
        "Tasks" to reminders.count { !it.isOccasion() },
        "Events" to reminders.count { it.isOccasion() },
        "Birthdays" to reminders.count { it.category == "Birthday" },
        "Important" to reminders.count { !it.isOccasion() && it.priority in setOf("Important", "Urgent", "High") },
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(reminderLabel("At a glance"), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), maxItemsInEachRow = columns) {
            val icons = listOf(Icons.Default.List, Icons.Default.DateRange, Icons.Default.Star, Icons.Default.Warning)
            counts.forEachIndexed { index, (label, count) ->
                HomeTile(label, icons[index], Modifier.weight(1f), count) { onSelect(label) }
            }
        }
        Text(reminderLabel("Quick actions"), Modifier.padding(top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), maxItemsInEachRow = columns) {
            listOf("Add task" to Icons.Default.Add, "Family" to Icons.Default.Person,
                "Notes" to Icons.Default.Edit, "Utilities" to Icons.Default.Build).forEach { (label, icon) ->
                HomeTile(label, icon, Modifier.weight(1f)) { onSelect(label) }
            }
        }
    }
}

@Composable
private fun HomeTile(label: String, icon: ImageVector, modifier: Modifier, count: Int? = null, click: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val priority = label == "Important"
    val primary = label == "Add task"
    val ink = if (priority) colors.onTertiaryContainer else colors.primary
    Surface(onClick = click, modifier = modifier.heightIn(min = if (count != null) 81.dp else 68.dp),
        shape = RoundedCornerShape(13.dp), border = BorderStroke(1.dp, if (priority || primary) Color.Transparent else colors.outlineVariant),
        color = if (priority) colors.tertiaryContainer else if (primary) colors.primaryContainer else colors.surface) {
        Column(Modifier.padding(vertical = 8.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
            if (count != null) Text(count.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = if (priority) ink else colors.onSurface)
            val glyph = when (label) { "Add task" -> "Add"; "Birthdays" -> "Birthday"; else -> label }
            if (count == null) Box(Modifier.size(34.dp).background(if (primary) colors.primary else colors.primaryContainer, RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center) { Glyph(glyph, Modifier.size(20.dp), if (primary) colors.onPrimary else colors.primary) }
            else Glyph(glyph, Modifier.size(19.dp), ink)
            Text(reminderLabel(label), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}
