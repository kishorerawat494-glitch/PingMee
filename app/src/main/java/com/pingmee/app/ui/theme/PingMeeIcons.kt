package com.pingmee.app.ui.theme

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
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

/**
 * Replace artwork in res/drawable-nodpi using the existing basename, or add a
 * PNG/WebP or vector drawable and reference its R.drawable ID here. Rebuild.
 * Use stable category names, never translated labels. Custom images keep their colors.
 */
internal object PingMeeIcons {
    @DrawableRes val home_action_quick_add = R.drawable.home_action_quick_add
    @DrawableRes val home_action_utilities = R.drawable.home_action_utilities
    @DrawableRes val home_family_members = R.drawable.home_family_members
    @DrawableRes val home_next_briefcase = R.drawable.home_next_briefcase
    @DrawableRes val home_stat_birthdays = R.drawable.home_stat_birthdays
    @DrawableRes val home_stat_events = R.drawable.home_stat_events
    @DrawableRes val home_stat_important = R.drawable.home_stat_important
    @DrawableRes val home_stat_tasks = R.drawable.home_stat_tasks
    @DrawableRes val nav_icon_events = R.drawable.nav_icon_events
    @DrawableRes val nav_icon_home = R.drawable.nav_icon_home
    @DrawableRes val nav_icon_planner = R.drawable.nav_icon_planner
    @DrawableRes val nav_icon_tasks = R.drawable.nav_icon_tasks
    @DrawableRes val onboarding_hero_family = R.drawable.onboarding_hero_family
    @DrawableRes val onboarding_hero_planner = R.drawable.onboarding_hero_planner
    @DrawableRes val onboarding_hero_setup = R.drawable.onboarding_hero_setup
    @DrawableRes val onboarding_hero_speak = R.drawable.onboarding_hero_speak
    @DrawableRes val onboarding_perm_alarms = R.drawable.onboarding_perm_alarms
    @DrawableRes val onboarding_perm_microphone = R.drawable.onboarding_perm_microphone
    @DrawableRes val onboarding_perm_notifications = R.drawable.onboarding_perm_notifications
    @DrawableRes val pingmee_auth_mark = R.drawable.pingmee_auth_mark
    @DrawableRes val speak_floating_mic = R.drawable.speak_floating_mic

    // An action can use a Material vector or a full-color drawable, e.g.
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
    val ArrowForward = Action(Icons.AutoMirrored.Filled.ArrowForward)
    val KeyboardArrowRight = Action(Icons.AutoMirrored.Filled.KeyboardArrowRight)

    // Add e.g. "Health" to R.drawable.pill here to override the native glyph
    // everywhere, including the next-reminder card.
    val artwork = mapOf(
        "Work" to home_next_briefcase,
        "Birthday" to home_stat_birthdays,
        "Event" to home_stat_events,
        "Personal" to pingmee_auth_mark,
        "Family" to home_family_members,
        "Other" to onboarding_perm_notifications,
        "Inbox" to onboarding_perm_notifications,
    )

    fun glyph(key: String) = when (key) {
        "Study" -> "Notes"
        "Bills", "Food", "Groceries", "Shopping", "Transport" -> "Wallet"
        "Occasions" -> "Events"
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
        Image(painterResource(action.resource), contentDescription, modifier.size(24.dp))
    } else {
        Icon(requireNotNull(action.vector), contentDescription, modifier, tint)
    }
}
