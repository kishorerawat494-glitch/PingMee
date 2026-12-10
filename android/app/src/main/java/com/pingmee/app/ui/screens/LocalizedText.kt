package com.pingmee.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pingmee.app.R
import com.pingmee.app.ui.LocaleRules

internal val appLanguageChoices=listOf("en" to "English","hi" to "हिन्दी","ru" to "Русский","fr" to "Français","it" to "Italiano","pt" to "Português","es" to "Español","de" to "Deutsch","ar" to "العربية","ja" to "日本語","ko" to "한국어","id" to "Bahasa Indonesia")
internal fun appLanguageName(tag:String)=LocaleRules.primaryLanguage(tag).let { primary -> appLanguageChoices.firstOrNull { it.first == primary }?.second }
@Composable internal fun localizedOption(v:String):String=when(v){
    "Once"->stringResource(R.string.pm_once)
    "Daily"->stringResource(R.string.pm_daily)
    "Weekly"->stringResource(R.string.pm_weekly)
    "Monthly"->stringResource(R.string.pm_monthly)
    "Yearly"->stringResource(R.string.pm_yearly)
    "Normal"->stringResource(R.string.pm_normal)
    "Low"->stringResource(R.string.pm_low)
    "High"->stringResource(R.string.pm_high)
    "Urgent"->stringResource(R.string.pm_urgent)
    "Personal"->stringResource(R.string.pm_personal)
    "Work"->stringResource(R.string.pm_work)
    "Health"->stringResource(R.string.pm_health)
    "Study"->stringResource(R.string.pm_study)
    "Bills"->stringResource(R.string.pm_bills)
    "Other"->stringResource(R.string.pm_other)
    else->v
}
