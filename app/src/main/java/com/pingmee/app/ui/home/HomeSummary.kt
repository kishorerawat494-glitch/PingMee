package com.pingmee.app.ui.home

import com.pingmee.app.ui.theme.PingMeeIcons
import com.pingmee.app.ui.theme.CatalogIcon

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import com.pingmee.app.ui.theme.ActionGradient
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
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
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle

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
    val dateFormatter = remember(locale) {
        val datePattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEEMMMMd")
        DateTimeFormatter.ofPattern(datePattern, locale).withDecimalStyle(DecimalStyle.of(locale))
    }
    val formattedDate = today.format(dateFormatter)
    val integerFormatter = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val formattedCount = integerFormatter.format(count)
    val greeting = name?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.pm_hello_named, it) }
        ?: reminderLabel("Hello")

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PingMeeBrandBar {
            IconButton(onClick = inbox, modifier = Modifier.testTag("home_inbox_button")) {
                BadgedBox(badge = { if (count > 0) Badge { Text(formattedCount) } }) {
                    val inboxLabel = reminderLabel("Inbox")
                    CatalogIcon(
                        PingMeeIcons.Notifications,
                        if (count > 0) "$inboxLabel · $formattedCount" else inboxLabel,
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
            if (onProfile != null) {
                val profileLabel = stringResource(R.string.account_ui_profile)
                IconButton(onClick = onProfile, modifier = Modifier.testTag("home_profile_button").semantics { contentDescription = profileLabel }) {
                    Glyph(
                        "Profile",
                        modifier = Modifier.size(22.dp),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            IconButton(onClick = settings, modifier = Modifier.testTag("home_settings_button")) {
                CatalogIcon(
                    PingMeeIcons.Settings,
                    stringResource(R.string.open_settings),
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                greeting,
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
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

    val locale = LocalConfiguration.current.locales[0]
    val numberFormat = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Use the available width relative to text size; preserve ordering as rows wrap.
        val textWidth = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f)
        val statsPerRow = if (textWidth >= 288.dp) 4 else 2
        val actionsPerRow = if (textWidth >= 264.dp) 3 else 1
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = colors.surfaceContainerLow,
                shadowElevation = 1.dp,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.65f)),
            ) {
                Column(
                    Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    stats.chunked(statsPerRow).forEach { group ->
                        Row(
                            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            group.forEachIndexed { index, (key, count, highlight) ->
                                if (index > 0) {
                                    Box(
                                        Modifier.width(1.dp).fillMaxHeight(0.62f)
                                            .background(colors.outlineVariant.copy(alpha = 0.55f)),
                                    )
                                }
                                StatColumn(
                                    key = key,
                                    formattedCount = numberFormat.format(count),
                                    highlight = highlight,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onSelect(key) },
                                )
                            }
                        }
                    }
                }
            }

            val actions = listOf("Add task", "Quick add", "Utilities")
            actions.chunked(actionsPerRow).forEach { group ->
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    group.forEach { key ->
                        val actionModifier = Modifier.weight(1f).fillMaxHeight()
                        when (key) {
                            "Add task" -> HomeAddAction(actionModifier) { onSelect(key) }
                            "Quick add" -> HomeInlineAction(key, "home_quick_add", actionModifier) { onSelect(key) }
                            else -> HomeInlineAction(key, "home_tile_utilities", actionModifier) { onSelect(key) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeAddAction(modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 56.dp).testTag("home_add_task"),
        shape = RoundedCornerShape(18.dp),
        color = Color.Transparent,
        shadowElevation = 3.dp,
    ) {
        Column(
            modifier = Modifier
                .background(ActionGradient, RoundedCornerShape(18.dp))
                .padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            CatalogIcon(
                PingMeeIcons.Add,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = Color.White,
            )
            Text(
                reminderLabel("Add task"),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun StatColumn(
    key: String,
    formattedCount: String,
    highlight: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val ink = if (highlight) colors.onTertiaryContainer else colors.onSurface
    val tint = if (highlight) colors.tertiaryContainer else Color.Transparent
    val tag = "home_tile_${key.lowercase().replace(' ', '_')}"

    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 84.dp).testTag(tag),
        shape = RoundedCornerShape(14.dp),
        color = tint,
        contentColor = ink,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 4.dp, horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
        ) {
            Text(
                formattedCount,
                style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = ink,
            )
            Glyph(key, Modifier.size(24.dp), if (highlight) ink else colors.primary)
            Text(
                reminderLabel(key),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = if (highlight) ink else colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun HomeInlineAction(
    key: String,
    tag: String,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 56.dp).testTag(tag),
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        contentColor = colors.onSurface,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Glyph(key, Modifier.size(24.dp), colors.primary)
            Text(
                if (key == "Quick add") stringResource(R.string.pm_quick_add) else reminderLabel(key),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
            )
        }
    }
}
