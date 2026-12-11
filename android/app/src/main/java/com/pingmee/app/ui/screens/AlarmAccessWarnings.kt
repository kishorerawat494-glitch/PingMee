package com.pingmee.app.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pingmee.app.R
import com.pingmee.app.ui.data.AppData

internal fun AppData?.hasAlarmAccessWarning(): Boolean =
    this != null && (!exactAlarms || !fullScreenAlarms)

@Composable
internal fun AlarmAccessWarnings(data: AppData?, palette: HomePalette) {
    if (!data.hasAlarmAccessWarning() || data == null) return
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!data.exactAlarms && Build.VERSION.SDK_INT >= 31) {
            AlarmAccessWarning(R.string.pm_alarm_exact_access_warning, "pingmee:alarm:exact-access", palette) {
                openAlarmAccess(context, Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
            }
        }
        if (!data.fullScreenAlarms && Build.VERSION.SDK_INT >= 34) {
            AlarmAccessWarning(R.string.pm_alarm_full_screen_access_warning, "pingmee:alarm:full-screen-access", palette) {
                openAlarmAccess(context, Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
            }
        }
    }
}

@Composable
private fun AlarmAccessWarning(label: Int, tag: String, palette: HomePalette, open: () -> Unit) {
    Surface(
        onClick = open,
        shape = RoundedCornerShape(14.dp),
        color = palette.lilac,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(painterResource(R.drawable.pm_home_bell), null, Modifier.size(20.dp), tint = palette.violet)
            Text(stringResource(label), color = palette.ink, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun openAlarmAccess(context: Context, action: String) {
    val uri = Uri.fromParts("package", context.packageName, null)
    fun launch(settingsAction: String): Boolean = try {
        context.startActivity(Intent(settingsAction, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
    if (!launch(action)) launch(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
}
