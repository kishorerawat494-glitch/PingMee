package com.pingmee.app.ui.utilities

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pingmee.app.R
import com.pingmee.app.ui.reminderLabel

// Storage keys stay stable even if the app language changes.
@Composable
internal fun utilityLabel(key: String): String = when (key) {
    "Food" -> stringResource(R.string.ui_food)
    "Groceries" -> stringResource(R.string.ui_groceries)
    "Transport" -> stringResource(R.string.ui_transport)
    "Shopping" -> stringResource(R.string.ui_shopping)
    "Mindfulness" -> stringResource(R.string.ui_mindful)
    "Learning" -> stringResource(R.string.ui_learning)
    "Focus" -> stringResource(R.string.ui_focus)
    "Short break" -> stringResource(R.string.ui_short_break)
    "Long break" -> stringResource(R.string.ui_long_break)
    "Pending" -> stringResource(R.string.ui_pending)
    "Spouse" -> stringResource(R.string.ui_spouse)
    "Mom" -> stringResource(R.string.ui_mom)
    "Dad" -> stringResource(R.string.ui_dad)
    "Sibling" -> stringResource(R.string.ui_sibling)
    else -> reminderLabel(key)
}
