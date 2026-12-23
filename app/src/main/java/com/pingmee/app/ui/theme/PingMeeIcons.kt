package com.pingmee.app.ui.theme

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.pingmee.app.R

/** Shared icon keys are independent of translated labels. */
internal object PingMeeIcons {
    @DrawableRes val onboarding_hero_family = R.drawable.onboarding_hero_family
    @DrawableRes val onboarding_hero_planner = R.drawable.onboarding_hero_planner
    @DrawableRes val onboarding_hero_setup = R.drawable.onboarding_hero_setup
    @DrawableRes val onboarding_hero_speak = R.drawable.onboarding_hero_speak

    // An action can use a Material vector or a tinted drawable, e.g.
    // val Add = Action(R.drawable.my_add_icon)
    class Action(val vector: ImageVector?, @DrawableRes val resource: Int?) {
        constructor(vector: ImageVector) : this(vector, null)
        constructor(@DrawableRes resource: Int) : this(null, resource)
    }

    val Add = Action(Icons.Outlined.Add)
    val Check = Action(Icons.Outlined.Check)
    val Close = Action(Icons.Outlined.Close)
    val Edit = Action(Icons.Outlined.Edit)
    val Delete = Action(Icons.Outlined.Delete)
    val Email = Action(Icons.Outlined.Email)
    val LocationOn = Action(Icons.Outlined.LocationOn)
    val Lock = Action(Icons.Outlined.Lock)
    val MoreVert = Action(Icons.Outlined.MoreVert)
    val Notifications = Action(R.drawable.pm_line_bell)
    val Person = Action(Icons.Outlined.Person)
    val Phone = Action(Icons.Outlined.Phone)
    val Search = Action(Icons.Outlined.Search)
    val Settings = Action(Icons.Outlined.Settings)
    val Info = Action(Icons.Outlined.Info)
    val ArrowBack = Action(Icons.AutoMirrored.Filled.ArrowBack)
    val KeyboardArrowLeft = Action(Icons.AutoMirrored.Filled.KeyboardArrowLeft)
    val Expand = Action(Icons.Outlined.KeyboardArrowDown)
    val Collapse = Action(Icons.Outlined.KeyboardArrowUp)
    val KeyboardArrowRight = Action(Icons.AutoMirrored.Filled.KeyboardArrowRight)
    val Camera = Action(R.drawable.pm_line_camera)
    val Alarm = Action(R.drawable.pm_line_alarm)
    val Appearance = Action(R.drawable.pm_line_appearance)
    val Language = Action(R.drawable.pm_line_language)
    val Copy = Action(R.drawable.pm_line_copy)
    val Repeat = Action(R.drawable.pm_line_repeat)

    // Replace a semantic key once. Exact matches take precedence over shared aliases.
    private val artwork = mapOf(
        "Home" to Action(R.drawable.pm_line_home),
        "Tasks" to Action(R.drawable.pm_line_tasks),
        "Planner" to Action(R.drawable.pm_line_planner),
        "Clock" to Action(R.drawable.pm_line_clock),
        "Events" to Action(R.drawable.pm_line_events),
        "Speak" to Action(R.drawable.pm_line_mic),
        "Quick add" to Action(R.drawable.pm_line_quick),
        "Important" to Action(R.drawable.pm_line_star),
        "Birthday" to Action(R.drawable.pm_line_cake),
        "Anniversary" to Action(Icons.Outlined.FavoriteBorder),
        "Work" to Action(R.drawable.pm_line_briefcase),
        "Health" to Action(R.drawable.pm_line_health),
        "Fitness" to Action(R.drawable.pm_line_fitness),
        "Family" to Action(R.drawable.pm_line_family),
        "Calculator" to Action(R.drawable.pm_line_calculator),
        "Habit" to Action(R.drawable.pm_line_habit),
        "Focus" to Action(R.drawable.pm_line_focus),
        "Wallet" to Action(R.drawable.pm_line_wallet),
        "Utilities" to Action(R.drawable.pm_line_utilities),
        "Notes" to Action(R.drawable.pm_line_notes),
        "Inbox" to Notifications,
        "Profile" to Person,
        "Settings" to Settings,
        "Add" to Add,
        "Check" to Check,
        "Back" to KeyboardArrowLeft,
        "ChevronRight" to KeyboardArrowRight,
        "Edit" to Edit,
        "Delete" to Delete,
        "Search" to Search,
        "Close" to Close,
        "Camera" to Camera,
        "Alarm" to Alarm,
        "Appearance" to Appearance,
        "Language" to Language,
        "Lock" to Lock,
        "Copy" to Copy,
        "Repeat" to Repeat,
        "Play" to Action(Icons.Outlined.PlayArrow),
        "Pause" to Action(R.drawable.pm_line_pause),
    )

    private fun resolve(key: String): Action? = artwork[key] ?: artwork[glyph(key)]

    fun action(key: String): Action = resolve(key) ?: Notifications

    @DrawableRes
    fun drawable(key: String): Int? = resolve(key)?.resource

    // The Events destination keeps its flag. Individual event reminders use a calendar.
    fun reminderKey(category: String, eventCategory: String? = null): String = when {
        category == "Anniversary" && eventCategory == "Work" -> "Work"
        category == "Event" -> "Calendar"
        else -> category
    }

    fun glyph(key: String) = when (key) {
        "Study", "Note", "Quick Notes" -> "Notes"
        "Bills", "Food", "Groceries", "Shopping", "Transport", "Expense Tracker", "Expenses" -> "Wallet"
        "Occasions", "Event" -> "Events"
        "Date", "Calendar" -> "Planner"
        "Microphone" -> "Speak"
        "To-do", "Checklists" -> "Tasks"
        "Personal" -> "Profile"
        "Other" -> "Inbox"
        "Birthdays" -> "Birthday"
        "Work Anniversary" -> "Work"
        "Wedding Anniversary" -> "Anniversary"
        "Habits" -> "Habit"
        "Focus Mode" -> "Focus"
        else -> key
    }
}

@Composable
internal fun CatalogIcon(
    action: PingMeeIcons.Action,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    if (action.resource != null) {
        Icon(painterResource(action.resource), contentDescription, modifier.size(24.dp), tint)
    } else {
        Icon(requireNotNull(action.vector), contentDescription, modifier, tint)
    }
}
