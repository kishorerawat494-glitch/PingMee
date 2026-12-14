package com.pingmee.app.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pingmee.app.R
import com.pingmee.app.data.Reminder
import com.pingmee.app.ui.reminderLabel
import com.pingmee.app.ui.theme.Glyph
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun HomeHeader(name: String?, today: LocalDate, count: Int, settings: () -> Unit, inbox: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val datePattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEMMMd")
    val formattedDate = today.format(DateTimeFormatter.ofPattern(datePattern, locale))
    val greeting = name?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.pm_hello_named, it) }
        ?: reminderLabel("Hello")

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                formattedDate,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.4.sp,
            )
            Text(
                greeting,
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        FilledTonalIconButton(onClick = inbox, modifier = Modifier.testTag("home_inbox_button")) {
            BadgedBox(badge = { if (count > 0) Badge { Text(count.toString()) } }) {
                val inboxLabel = reminderLabel("Inbox")
                Icon(Icons.Default.Notifications, if (count > 0) "$inboxLabel · $count" else inboxLabel)
            }
        }
        FilledTonalIconButton(onClick = settings, modifier = Modifier.testTag("home_settings_button")) {
            Icon(Icons.Default.Settings, stringResource(R.string.open_settings))
        }
    }
}

@Composable
fun HomeSummary(reminders: List<Reminder>, onSelect: (String) -> Unit) {
    val taskCount = reminders.count { !it.isOccasion() }
    val importantCount = reminders.count { !it.isOccasion() && it.priority in setOf("Important", "Urgent", "High") }
    val occasionCount = reminders.count { it.isOccasion() }

    val stats = listOf(
        Triple("Tasks", taskCount, false),
        Triple("Important", importantCount, importantCount > 0),
        Triple("Events", occasionCount, false),
    )
    val shortcuts = listOf(
        "Family" to "Family",
        "Notes" to "Notes",
        "To-do lists" to "Tasks",
        "Utilities" to "Utilities",
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            stats.forEach { (key, count, highlight) ->
                StatPill(
                    key = key,
                    count = count,
                    highlight = highlight,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelect(key) },
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            shortcuts.forEach { (key, glyphName) ->
                ShortcutTile(
                    key = key,
                    glyphName = glyphName,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelect(key) },
                )
            }
        }
    }
}

@Composable
private fun StatPill(
    key: String,
    count: Int,
    highlight: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val bg = if (highlight) colors.tertiaryContainer else colors.surface
    val fg = if (highlight) colors.onTertiaryContainer else colors.onSurface
    val border = if (highlight) Color.Transparent else colors.outlineVariant
    val tag = "home_tile_${key.lowercase().replace(' ', '_')}"

    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 64.dp).testTag(tag),
        shape = RoundedCornerShape(16.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            Text(
                count.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = fg,
            )
            Text(
                reminderLabel(key),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = fg.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ShortcutTile(
    key: String,
    glyphName: String,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val tag = "home_tile_${key.lowercase().replace(' ', '_')}"

    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 68.dp).testTag(tag),
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.75f)),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .background(colors.primaryContainer, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Glyph(glyphName, Modifier.size(16.dp), colors.onPrimaryContainer)
            }
            Text(
                if (key == "To-do lists") reminderLabel("To-dos") else reminderLabel(key),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
