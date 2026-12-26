package com.pingmee.app.ui.home

import android.text.BidiFormatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pingmee.app.R
import com.pingmee.app.data.Reminder
import com.pingmee.app.ui.reminderLabel
import com.pingmee.app.ui.theme.CatalogIcon
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.PingMeeBrandBar
import com.pingmee.app.ui.theme.PingMeeIcons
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
    val hello = reminderLabel("Hello")
    val greeting = name?.takeIf { it.isNotBlank() }?.let {
        val displayName = BidiFormatter.getInstance(locale).unicodeWrap(it)
        // The named greeting resource is English-only.
        if (locale.language == "en") stringResource(R.string.pm_hello_named, displayName) else "$hello $displayName"
    } ?: hello
    val colors = MaterialTheme.colorScheme

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PingMeeBrandBar {
            IconButton(onClick = inbox, modifier = Modifier.testTag("home_inbox_button")) {
                BadgedBox(badge = {
                    if (count > 0) {
                        // Announce the count once, as part of the inbox button.
                        Badge(Modifier.clearAndSetSemantics {}) { Text(formattedCount) }
                    }
                }) {
                    val inboxLabel = reminderLabel("Inbox")
                    CatalogIcon(
                        PingMeeIcons.Notifications,
                        if (count > 0) "$inboxLabel · $formattedCount" else inboxLabel,
                        tint = colors.onBackground,
                    )
                }
            }
            if (onProfile != null) {
                FilledTonalIconButton(onClick = onProfile, modifier = Modifier.testTag("home_profile_button")) {
                    CatalogIcon(
                        PingMeeIcons.Person,
                        stringResource(R.string.account_ui_profile),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            IconButton(onClick = settings, modifier = Modifier.testTag("home_settings_button")) {
                CatalogIcon(
                    PingMeeIcons.Settings,
                    stringResource(R.string.open_settings),
                    tint = colors.onBackground,
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                greeting,
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = colors.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Glyph("Date", Modifier.size(16.dp), colors.secondary)
                Text(formattedDate, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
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

    val locale = LocalConfiguration.current.locales[0]
    val numberFormat = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val stats = listOf(
        "Tasks" to taskCount,
        "Events" to occasionCount,
        "Birthdays" to birthdayCount,
        "Important" to importantCount,
    ).map { (key, count) ->
        HomeStat(key, reminderLabel(key), numberFormat.format(count), key == "Important" && count > 0)
    }
    val numberStyle = MaterialTheme.typography.titleLarge.copy(
        fontFamily = MaterialTheme.typography.bodyLarge.fontFamily,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum",
    )
    val labelStyle = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
    val actionLabelStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
    val actionKeys = listOf("Add task", "Quick add", "Utilities")
    val quickAddLabel = stringResource(R.string.pm_quick_add)
    val actionLabels = actionKeys.map { key ->
        if (key == "Quick add") quickAddLabel else reminderLabel(key)
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // Keep the icon and count together. Translations and grouped numbers can be much wider.
    val statWidth = remember(stats, labelStyle, numberStyle, density, measurer) {
        with(density) {
            stats.maxOf {
                maxOf(
                    measurer.measure(it.label, labelStyle).size.width.toDp(),
                    measurer.measure(it.value, numberStyle).size.width.toDp() + 26.dp,
                )
            } + 10.dp
        }
    }
    val stackedActionWidth = remember(actionLabels, actionLabelStyle, density, measurer) {
        with(density) {
            actionLabels.maxOf {
                measurer.measure(it, actionLabelStyle).size.width.toDp()
            } + 16.dp
        }
    }
    val inlineActionWidth = remember(actionLabels, actionLabelStyle, density, measurer) {
        with(density) {
            actionLabels.maxOf {
                measurer.measure(it, actionLabelStyle).size.width.toDp()
            } + 58.dp
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val available = maxWidth - 8.dp
        val statsPerRow = when {
            available >= statWidth * 4 -> 4
            available >= statWidth * 2 -> 2
            else -> 1
        }
        val actionsPerRow = if (maxWidth >= stackedActionWidth * 3 + 16.dp) 3 else 1
        val iconBesideLabel = actionsPerRow == 1 || maxWidth >= inlineActionWidth * 3 + 16.dp
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                Column(
                    Modifier.padding(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    stats.chunked(statsPerRow).forEach { group ->
                        Row(
                            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            group.forEachIndexed { index, stat ->
                                if (index > 0) {
                                    VerticalDivider(Modifier.fillMaxHeight(0.54f), color = colors.outlineVariant)
                                }
                                StatColumn(
                                    stat = stat,
                                    numberStyle = numberStyle,
                                    labelStyle = labelStyle,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    onClick = { onSelect(stat.key) },
                                )
                            }
                        }
                    }
                }
            }

            actionKeys.chunked(actionsPerRow).forEach { group ->
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    group.forEach { key ->
                        HomeAction(
                            key = key,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            iconBesideLabel = iconBesideLabel,
                            onClick = { onSelect(key) },
                        )
                    }
                }
            }
        }
    }
}

private data class HomeStat(val key: String, val label: String, val value: String, val highlight: Boolean)

@Composable
private fun StatColumn(
    stat: HomeStat,
    numberStyle: TextStyle,
    labelStyle: TextStyle,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 68.dp).testTag("home_tile_${stat.key.lowercase()}"),
        shape = RoundedCornerShape(16.dp),
        color = if (stat.highlight) colors.tertiaryContainer else Color.Transparent,
        contentColor = if (stat.highlight) colors.onTertiaryContainer else colors.onSurface,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val categoryIcon = when (stat.key) {
                    "Tasks" -> "task"
                    "Events" -> "event"
                    "Birthdays" -> "birthday"
                    "Important" -> "important"
                    else -> "task"
                }
                Glyph(PingMeeIcons.reminderKey(categoryIcon), Modifier.size(20.dp),
                    if (stat.highlight) colors.onTertiaryContainer else colors.primary)
                Text(stat.value, style = numberStyle)
            }
            Text(
                stat.label,
                textAlign = TextAlign.Center,
                style = labelStyle,
                color = if (stat.highlight) colors.onTertiaryContainer else colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HomeAction(
    key: String,
    modifier: Modifier,
    iconBesideLabel: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val primary = key == "Add task"
    val tag = when (key) {
        "Add task" -> "home_add_task"
        "Quick add" -> "home_quick_add"
        else -> "home_tile_utilities"
    }
    val ink = if (primary) colors.onPrimary else colors.primary
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 52.dp).testTag(tag),
        shape = MaterialTheme.shapes.medium,
        color = if (primary) colors.primary else colors.surface,
        contentColor = ink,
        border = if (primary) null else BorderStroke(1.dp, colors.outlineVariant),
    ) {
        val content: @Composable () -> Unit = {
            Glyph(if (primary) "Add" else key, Modifier.size(22.dp), ink)
            Text(
                if (key == "Quick add") stringResource(R.string.pm_quick_add) else reminderLabel(key),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (iconBesideLabel) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) { content() }
        } else {
            Column(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) { content() }
        }
    }
}
