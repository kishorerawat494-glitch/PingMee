package com.pingmee.app.ui.theme

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Info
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

    val Add = Action(Icons.Filled.Add)
    val Check = Action(Icons.Filled.Check)
    val Close = Action(Icons.Filled.Close)
    val Edit = Action(Icons.Filled.Edit)
    val Email = Action(Icons.Filled.Email)
    val LocationOn = Action(Icons.Filled.LocationOn)
    val Lock = Action(Icons.Filled.Lock)
    val MoreVert = Action(Icons.Filled.MoreVert)
    val Notifications = Action(Icons.Filled.Notifications)
    val Person = Action(Icons.Filled.Person)
    val Phone = Action(Icons.Filled.Phone)
    val Search = Action(Icons.Filled.Search)
    val Settings = Action(Icons.Filled.Settings)
    val Info = Action(Icons.Outlined.Info)
    val ArrowBack = Action(Icons.AutoMirrored.Filled.ArrowBack)
    val KeyboardArrowLeft = Action(Icons.AutoMirrored.Filled.KeyboardArrowLeft)
    val Expand = Action(Icons.Filled.KeyboardArrowDown)
    val Collapse = Action(Icons.Filled.KeyboardArrowUp)
    val KeyboardArrowRight = Action(Icons.AutoMirrored.Filled.KeyboardArrowRight)

    // Add a 24dp vector once, e.g. "Meeting" to R.drawable.pm_line_meeting.
    // Home, lists, editors and navigation resolve the same stable keys.
    private val artwork = mapOf(
        "Home" to R.drawable.pm_line_home,
        "Tasks" to R.drawable.pm_line_tasks,
        "Planner" to R.drawable.pm_line_planner,
        "Clock" to R.drawable.pm_line_clock,
        "Events" to R.drawable.pm_line_events,
        "Speak" to R.drawable.pm_line_mic,
        "Quick add" to R.drawable.pm_line_quick,
        "Inbox" to R.drawable.pm_line_bell,
        "Important" to R.drawable.pm_line_star,
    )

    @DrawableRes
    fun drawable(key: String): Int? = artwork[key] ?: artwork[glyph(key)]

    fun glyph(key: String) = when (key) {
        "Study" -> "Notes"
        "Bills", "Food", "Groceries", "Shopping", "Transport" -> "Wallet"
        "Occasions", "Event" -> "Events"
        "Date" -> "Planner"
        "Microphone" -> "Speak"
        "To-do" -> "Tasks"
        "Personal" -> "Profile"
        "Other" -> "Inbox"
        "Birthdays" -> "Birthday"
        "Habits" -> "Habit"
        "Checklists" -> "Tasks"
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
