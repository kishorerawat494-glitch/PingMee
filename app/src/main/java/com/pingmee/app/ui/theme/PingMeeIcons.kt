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
    @DrawableRes val onboarding_hero_setup = R.drawable.onboarding_hero_setup

    // An action can use a Material vector or a tinted drawable, e.g.
    // val Add = Action(R.drawable.my_add_icon)
    class Action(val vector: ImageVector?, @DrawableRes val resource: Int?, val fullColor: Boolean = false) {
        constructor(vector: ImageVector) : this(vector, null)
        constructor(@DrawableRes resource: Int, fullColor: Boolean = false) : this(null, resource, fullColor)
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

    // Approved B artwork is restricted to navigation and the floating voice action.
    // Date controls, utility actions, and category artwork retain their own catalog.
    private val navigationArtwork = mapOf(
        "Home" to Action(R.drawable.pm_nav_home, fullColor = true),
        "Tasks" to Action(R.drawable.pm_nav_tasks, fullColor = true),
        "Planner" to Action(R.drawable.pm_nav_planner, fullColor = true),
        "Occasions" to Action(R.drawable.pm_nav_events, fullColor = true),
        "Speak" to Action(R.drawable.pm_nav_voice, fullColor = true),
    )

    fun navigationAction(key: String): Action =
        navigationArtwork[if (key == "Events") "Occasions" else key] ?: action(key)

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

    // Static references keep every approved WebP reachable under release resource shrinking.
    private val categoryArtwork = mapOf(
        "admission" to R.drawable.pm_category_admission,
        "alarm" to R.drawable.pm_category_alarm,
        "appointment" to R.drawable.pm_category_appointment,
        "assignment" to R.drawable.pm_category_assignment,
        "bank" to R.drawable.pm_category_bank,
        "bike" to R.drawable.pm_category_bike,
        "birthday" to R.drawable.pm_category_birthday,
        "bus" to R.drawable.pm_category_bus,
        "call" to R.drawable.pm_category_call,
        "car" to R.drawable.pm_category_car,
        "caregiving" to R.drawable.pm_category_caregiving,
        "celebration" to R.drawable.pm_category_celebration,
        "checkup" to R.drawable.pm_category_checkup,
        "children" to R.drawable.pm_category_children,
        "class" to R.drawable.pm_category_class,
        "cleaning" to R.drawable.pm_category_cleaning,
        "client" to R.drawable.pm_category_client,
        "cooking" to R.drawable.pm_category_cooking,
        "deadline" to R.drawable.pm_category_deadline,
        "delivery" to R.drawable.pm_category_delivery,
        "dentist" to R.drawable.pm_category_dentist,
        "doctor" to R.drawable.pm_category_doctor,
        "documents" to R.drawable.pm_category_documents,
        "electricity_bill" to R.drawable.pm_category_electricity_bill,
        "email" to R.drawable.pm_category_email,
        "event" to R.drawable.pm_category_event,
        "exam" to R.drawable.pm_category_exam,
        "eye_care" to R.drawable.pm_category_eye_care,
        "family" to R.drawable.pm_category_family,
        "family_meal" to R.drawable.pm_category_family_meal,
        "family_visit" to R.drawable.pm_category_family_visit,
        "festival" to R.drawable.pm_category_festival,
        "flight" to R.drawable.pm_category_flight,
        "focus" to R.drawable.pm_category_focus,
        "follow_up" to R.drawable.pm_category_follow_up,
        "fuel" to R.drawable.pm_category_fuel,
        "gardening" to R.drawable.pm_category_gardening,
        "gift" to R.drawable.pm_category_gift,
        "graduation" to R.drawable.pm_category_graduation,
        "grocery" to R.drawable.pm_category_grocery,
        "gym" to R.drawable.pm_category_gym,
        "habit" to R.drawable.pm_category_habit,
        "home_repair" to R.drawable.pm_category_home_repair,
        "homework" to R.drawable.pm_category_homework,
        "hospital" to R.drawable.pm_category_hospital,
        "hotel" to R.drawable.pm_category_hotel,
        "important" to R.drawable.pm_category_important,
        "insurance" to R.drawable.pm_category_insurance,
        "internet_bill" to R.drawable.pm_category_internet_bill,
        "interview" to R.drawable.pm_category_interview,
        "invitation" to R.drawable.pm_category_invitation,
        "lab_test" to R.drawable.pm_category_lab_test,
        "laundry" to R.drawable.pm_category_laundry,
        "library" to R.drawable.pm_category_library,
        "loan_emi" to R.drawable.pm_category_loan_emi,
        "location" to R.drawable.pm_category_location,
        "medicine" to R.drawable.pm_category_medicine,
        "meditation" to R.drawable.pm_category_meditation,
        "meeting" to R.drawable.pm_category_meeting,
        "message" to R.drawable.pm_category_message,
        "nutrition" to R.drawable.pm_category_nutrition,
        "office" to R.drawable.pm_category_office,
        "online_course" to R.drawable.pm_category_online_course,
        "parents" to R.drawable.pm_category_parents,
        "party" to R.drawable.pm_category_party,
        "passport" to R.drawable.pm_category_passport,
        "payment" to R.drawable.pm_category_payment,
        "pet_care" to R.drawable.pm_category_pet_care,
        "physiotherapy" to R.drawable.pm_category_physiotherapy,
        "presentation" to R.drawable.pm_category_presentation,
        "project" to R.drawable.pm_category_project,
        "reading" to R.drawable.pm_category_reading,
        "religious_observance" to R.drawable.pm_category_religious_observance,
        "rent" to R.drawable.pm_category_rent,
        "report" to R.drawable.pm_category_report,
        "revision" to R.drawable.pm_category_revision,
        "running" to R.drawable.pm_category_running,
        "savings" to R.drawable.pm_category_savings,
        "school_pickup" to R.drawable.pm_category_school_pickup,
        "shared_task" to R.drawable.pm_category_shared_task,
        "shopping" to R.drawable.pm_category_shopping,
        "skincare" to R.drawable.pm_category_skincare,
        "sleep" to R.drawable.pm_category_sleep,
        "study" to R.drawable.pm_category_study,
        "task" to R.drawable.pm_category_task,
        "tax" to R.drawable.pm_category_tax,
        "taxi" to R.drawable.pm_category_taxi,
        "train" to R.drawable.pm_category_train,
        "trip" to R.drawable.pm_category_trip,
        "vaccination" to R.drawable.pm_category_vaccination,
        "vehicle_service" to R.drawable.pm_category_vehicle_service,
        "video_call" to R.drawable.pm_category_video_call,
        "walking" to R.drawable.pm_category_walking,
        "water" to R.drawable.pm_category_water,
        "water_bill" to R.drawable.pm_category_water_bill,
        "wedding" to R.drawable.pm_category_wedding,
        "wedding_anniversary" to R.drawable.pm_category_wedding_anniversary,
        "work" to R.drawable.pm_category_work,
        "work_anniversary" to R.drawable.pm_category_work_anniversary,
        "yoga" to R.drawable.pm_category_yoga,
    )

    private fun resolve(key: String): Action? {
        if (key.startsWith(ReminderIconKeys.PREFIX)) {
            val resource = categoryArtwork[key.removePrefix(ReminderIconKeys.PREFIX)]
                ?: R.drawable.pm_category_task
            return Action(resource, fullColor = true)
        }
        return artwork[key] ?: artwork[glyph(key)]
    }

    fun action(key: String): Action = resolve(key) ?: Notifications

    @DrawableRes
    fun drawable(key: String): Int? = resolve(key)?.resource

    // Category artwork is separate from navigation and action glyphs.
    fun reminderKey(category: String, eventCategory: String? = null, title: String = ""): String =
        ReminderIconKeys.resolve(category, eventCategory, title)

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
        Icon(painterResource(action.resource), contentDescription, modifier.size(24.dp),
            if (action.fullColor) Color.Unspecified else tint)
    } else {
        Icon(requireNotNull(action.vector), contentDescription, modifier, tint)
    }
}
