package com.pingmee.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pingmee.app.R
import com.pingmee.app.data.Reminder
import com.pingmee.app.ui.reminderLabel
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.PingMeeBrandBar
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun HomeHeader(
    name: String?,
    today: LocalDate,
    count: Int,
    settings: () -> Unit,
    onProfile: (() -> Unit)? = null,
    inbox: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val datePattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEEMMMMd")
    val formattedDate = today.format(DateTimeFormatter.ofPattern(datePattern, locale))
    val greeting = name?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.pm_hello_named, it) }
        ?: reminderLabel("Hello")

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PingMeeBrandBar {
            IconButton(onClick = inbox, modifier = Modifier.testTag("home_inbox_button")) {
                BadgedBox(badge = { if (count > 0) Badge { Text(count.toString()) } }) {
                    val inboxLabel = reminderLabel("Inbox")
                    Icon(
                        Icons.Default.Notifications,
                        if (count > 0) "$inboxLabel · $count" else inboxLabel,
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
            if (onProfile != null) {
                IconButton(onClick = onProfile, modifier = Modifier.testTag("home_profile_button")) {
                    Glyph(
                        "Profile",
                        modifier = Modifier.size(22.dp),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            IconButton(onClick = settings, modifier = Modifier.testTag("home_settings_button")) {
                Icon(
                    Icons.Default.Settings,
                    stringResource(R.string.open_settings),
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                greeting,
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                formattedDate,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
fun HomeSummary(reminders: List<Reminder>, onSelect: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val taskCount = reminders.count { !it.isOccasion() }
    val occasionCount = reminders.count { it.isOccasion() }
    val birthdayCount = reminders.count { it.category == "Birthday" }
    val importantCount = reminders.count { !it.isOccasion() && it.priority in setOf("Important", "Urgent", "High") }

    val stats = listOf(
        Triple("Tasks", taskCount, false),
        Triple("Events", occasionCount, false),
        Triple("Birthdays", birthdayCount, false),
        Triple("Important", importantCount, importantCount > 0),
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            stats.forEach { (key, count, highlight) ->
                StatColumn(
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
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = { onSelect("Add task") },
                modifier = Modifier.heightIn(min = 44.dp).testTag("home_add_task"),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.secondary,
                    contentColor = colors.onSecondary,
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    reminderLabel("Add task"),
                    modifier = Modifier.padding(start = 6.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            HomeInlineAction(
                key = "Notes",
                glyphName = "Quick Notes",
                tag = "home_tile_notes",
                modifier = Modifier.weight(1f),
                onClick = { onSelect("Notes") },
            )
            HomeInlineAction(
                key = "Utilities",
                glyphName = "Utilities",
                tag = "home_tile_utilities",
                modifier = Modifier.weight(1f),
                onClick = { onSelect("Utilities") },
            )
        }
    }
}

@Composable
private fun StatColumn(
    key: String,
    count: Int,
    highlight: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val ink = if (highlight) colors.onTertiaryContainer else colors.onSurface
    val tag = "home_tile_${key.lowercase().replace(' ', '_')}"

    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 72.dp).testTag(tag),
        shape = RoundedCornerShape(14.dp),
        color = androidx.compose.ui.graphics.Color.Transparent,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Text(
                count.toString(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = ink,
            )
            Glyph(key, Modifier.size(20.dp), if (highlight) colors.onTertiaryContainer else colors.primary)
            Text(
                reminderLabel(key),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HomeInlineAction(
    key: String,
    glyphName: String,
    tag: String,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    TextButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 44.dp).testTag(tag),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Glyph(glyphName, Modifier.size(16.dp), colors.onSurface)
            Text(
                reminderLabel(key),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
