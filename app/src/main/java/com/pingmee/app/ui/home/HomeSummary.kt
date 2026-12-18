package com.pingmee.app.ui.home

import com.pingmee.app.ui.theme.PingMeeIcons
import com.pingmee.app.ui.theme.CatalogIcon

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import com.pingmee.app.ui.theme.ActionGradient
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
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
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
                    CatalogIcon(
                        PingMeeIcons.Notifications,
                        if (count > 0) "$inboxLabel · $count" else inboxLabel,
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

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = colors.surfaceContainerLow,
            shadowElevation = 1.dp,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.65f)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 10.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                stats.forEachIndexed { index, (key, count, highlight) ->
                    if (index > 0) {
                        Box(
                            Modifier
                                .width(1.dp)
                                .fillMaxHeight(0.62f)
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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = { onSelect("Add task") },
                modifier = Modifier.weight(1f).heightIn(min = 56.dp).testTag("home_add_task"),
                shape = RoundedCornerShape(18.dp),
                color = Color.Transparent,
                shadowElevation = 3.dp,
            ) {
                Column(
                    modifier = Modifier
                        .background(ActionGradient, RoundedCornerShape(18.dp))
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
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
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            HomeInlineAction(
                key = "Quick add",
                iconRes = PingMeeIcons.home_action_quick_add,
                tag = "home_quick_add",
                modifier = Modifier.weight(1f),
                onClick = { onSelect("Quick add") },
            )
            HomeInlineAction(
                key = "Utilities",
                iconRes = PingMeeIcons.home_action_utilities,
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

    val iconRes = when (key) {
        "Tasks" -> PingMeeIcons.home_stat_tasks
        "Events" -> PingMeeIcons.home_stat_events
        "Birthdays" -> PingMeeIcons.home_stat_birthdays
        else -> PingMeeIcons.home_stat_important
    }

    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 84.dp).testTag(tag),
        shape = RoundedCornerShape(14.dp),
        color = Color.Transparent,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 4.dp, horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
        ) {
            Text(
                count.toString(),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = ink,
            )
            Image(
                painter = painterResource(iconRes),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(if (key == "Birthdays") 42.dp else 38.dp),
            )
            Text(
                reminderLabel(key),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HomeInlineAction(
    key: String,
    @DrawableRes iconRes: Int,
    tag: String,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 56.dp).testTag(tag),
        shape = RoundedCornerShape(18.dp),
        color = colors.secondaryContainer.copy(alpha = 0.9f),
        contentColor = colors.onSurface,
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(22.dp),
            )
            Text(
                if (key == "Quick add") stringResource(R.string.pm_quick_add) else reminderLabel(key),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
