package com.pingmee.app.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Brush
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
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = colors.surfaceContainerLow,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 8.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                stats.forEachIndexed { index, (key, count, highlight) ->
                    if (index > 0) {
                        Box(
                            Modifier
                                .width(1.dp)
                                .fillMaxHeight(0.65f)
                                .background(colors.outlineVariant.copy(alpha = 0.55f)),
                        )
                    }
                    StatColumn(
                        key = key,
                        count = count,
                        highlight = highlight,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelect(key) },
                    )
                }
            }
        }

        val isDark = colors.background == Color(0xFF16121F)
        val addBrush = if (isDark) {
            Brush.horizontalGradient(listOf(colors.secondary, colors.primaryContainer))
        } else {
            Brush.horizontalGradient(listOf(Color(0xFF8347EB), Color(0xFF56189A)))
        }
        val addFg = if (isDark) colors.onBackground else Color.White

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = { onSelect("Add task") },
                modifier = Modifier.heightIn(min = 44.dp).testTag("home_add_task"),
                shape = RoundedCornerShape(999.dp),
                color = Color.Transparent,
                shadowElevation = 2.dp,
            ) {
                Row(
                    modifier = Modifier
                        .background(addBrush, RoundedCornerShape(999.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp), tint = addFg)
                    Text(
                        reminderLabel("Add task"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = addFg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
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
        modifier = modifier.heightIn(min = 76.dp).testTag(tag),
        shape = RoundedCornerShape(14.dp),
        color = Color.Transparent,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 4.dp, horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Text(
                count.toString(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = ink,
            )
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(
                        if (highlight) colors.tertiaryContainer else colors.primaryContainer,
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Glyph(key, Modifier.size(18.dp), if (highlight) colors.onTertiaryContainer else colors.primary)
            }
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
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 44.dp).testTag(tag),
        shape = RoundedCornerShape(999.dp),
        color = colors.secondaryContainer.copy(alpha = 0.85f),
        contentColor = colors.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        ) {
            Glyph(glyphName, Modifier.size(16.dp), colors.primary)
            Text(
                reminderLabel(key),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
