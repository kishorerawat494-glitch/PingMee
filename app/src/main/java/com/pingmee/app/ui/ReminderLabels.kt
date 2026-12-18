package com.pingmee.app.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pingmee.app.R
import java.util.Locale

// Database and navigation keys must remain stable across language changes.
@Composable
internal fun reminderLabel(value: String): String = when (value) {
    "Tasks" -> stringResource(R.string.nav_tasks)
    "Events" -> stringResource(R.string.nav_events)
    "Done" -> stringResource(R.string.done)
    "View notes" -> stringResource(R.string.view_notes)
    "Snooze 10 min" -> stringResource(R.string.snooze_ten)
    "Hello" -> stringResource(R.string.pm_hello)
    "At a glance" -> stringResource(R.string.pm_at_a_glance)
    "Quick actions" -> stringResource(R.string.pm_quick_actions)
    "Birthdays" -> stringResource(R.string.pm_birthdays)
    "Important" -> stringResource(R.string.pm_important)
    "Add task" -> stringResource(R.string.pm_add_task)
    "Family" -> stringResource(R.string.pm_family)
    "Notes" -> stringResource(R.string.pm_notes)
    "Utilities" -> stringResource(R.string.pm_utilities)
    "Today’s schedule" -> stringResource(R.string.pm_today_s_schedule)
    "See all" -> stringResource(R.string.pm_see_all)
    "Next reminder" -> stringResource(R.string.pm_next_reminder)
    "View reminder" -> stringResource(R.string.pm_view_reminder)
    "You’re all caught up" -> stringResource(R.string.pm_you_re_all_caught_up)
    "Today" -> stringResource(R.string.pm_today)
    "Tomorrow" -> stringResource(R.string.pm_tomorrow)
    "Upcoming" -> stringResource(R.string.pm_upcoming)
    "Completed" -> stringResource(R.string.pm_completed)
    "All" -> stringResource(R.string.pm_all)
    "Search reminders" -> stringResource(R.string.pm_search_reminders)
    "No reminders here yet" -> stringResource(R.string.pm_no_reminders_here_yet)
    "Day" -> stringResource(R.string.pm_day)
    "Week" -> stringResource(R.string.pm_week)
    "Month" -> stringResource(R.string.pm_month)
    "Birthday" -> stringResource(R.string.pm_birthday)
    "Anniversary" -> stringResource(R.string.pm_anniversary)
    "Event" -> stringResource(R.string.pm_event)
    "Personal" -> stringResource(R.string.pm_personal)
    "Work" -> stringResource(R.string.pm_work)
    "Health" -> stringResource(R.string.ui_health)
    "Fitness" -> stringResource(R.string.ui_fitness)
    "Study" -> stringResource(R.string.ui_study)
    "Bills" -> stringResource(R.string.ui_bills)
    "Other" -> stringResource(R.string.ui_other)
    "Once" -> stringResource(R.string.pm_once)
    "Daily" -> stringResource(R.string.pm_daily)
    "Weekly" -> stringResource(R.string.pm_weekly)
    "Monthly" -> stringResource(R.string.pm_monthly)
    "Yearly" -> stringResource(R.string.pm_yearly)
    "Edit" -> stringResource(R.string.pm_edit)
    "Delete" -> stringResource(R.string.pm_delete)
    "Save" -> stringResource(R.string.pm_save)
    "Cancel" -> stringResource(R.string.pm_cancel)
    "Inbox" -> stringResource(R.string.pm_inbox)
    "Title" -> stringResource(R.string.pm_title)
    "Category" -> stringResource(R.string.pm_category)
    "Priority" -> stringResource(R.string.pm_priority)
    "Repeat" -> stringResource(R.string.pm_repeat)
    "Low" -> stringResource(R.string.pm_low)
    "Normal" -> stringResource(R.string.pm_normal)
    "High" -> stringResource(R.string.pm_high)
    "Urgent" -> stringResource(R.string.pm_urgent)
    "Edit reminder" -> stringResource(R.string.pm_edit_reminder)
    "Saving…" -> stringResource(R.string.pm_saving)
    "Notes (optional)" -> stringResource(R.string.pm_notes_optional)
    "Spoken announcement (optional)" -> stringResource(R.string.pm_spoken_announcement_optional)
    "Days left" -> stringResource(R.string.pm_days_left)
    "Reminders" -> stringResource(R.string.pm_reminders)
    "Delete this reminder?" -> stringResource(R.string.pm_delete_this_reminder)
    "Missed" -> stringResource(R.string.pm_missed)
    "To-do lists" -> stringResource(R.string.pm_to_do_lists)
    "To-dos" -> stringResource(R.string.pm_to_do_lists)
    "Add note" -> stringResource(R.string.pm_add_note)
    "Add checklist" -> stringResource(R.string.pm_add_checklist)
    else -> value
}

internal fun localizedFamilyRelation(context: Context, raw: String?): String? {
    val normalized = raw?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
    val resId = when (normalized) {
        "mother" -> R.string.fam_rel_mother
        "father" -> R.string.fam_rel_father
        "daughter" -> R.string.fam_rel_daughter
        "son" -> R.string.fam_rel_son
        "sister" -> R.string.fam_rel_sister
        "brother" -> R.string.fam_rel_brother
        "spouse" -> R.string.fam_rel_spouse
        "friend" -> R.string.fam_rel_friend
        else -> null
    }
    return resId?.let(context::getString) ?: raw.replace('_', ' ').trim().takeIf { it.isNotBlank() }
}

internal fun displayFamilyRelation(context: Context, raw: String?): String? {
    val text = localizedFamilyRelation(context, raw) ?: return null
    val locale = context.resources.configuration.locales[0]
    return text.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
}

internal fun localizedMyFamilyRelation(context: Context, raw: String): String {
    val resId = when (raw.trim().lowercase(Locale.ROOT)) {
        "mother" -> R.string.fam_my_mother
        "father" -> R.string.fam_my_father
        "daughter" -> R.string.fam_my_daughter
        "son" -> R.string.fam_my_son
        "sister" -> R.string.fam_my_sister
        "brother" -> R.string.fam_my_brother
        "spouse" -> R.string.fam_my_spouse
        "friend" -> R.string.fam_my_friend
        else -> null
    }
    return resId?.let(context::getString)
        ?: context.getString(R.string.fam_my_relation, localizedFamilyRelation(context, raw) ?: raw)
}
