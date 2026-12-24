package com.pingmee.app.alarm

import com.pingmee.app.util.AppLog

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import com.pingmee.app.PingMeeApp
import com.pingmee.app.ui.utilities.FocusTimerStore

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ALLOWED_ACTIONS) return
        val pending = goAsync()
        val wakeLock = acquireBoundedWakeLock(context, "pingmee:boot-restore")
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val completed = withTimeoutOrNull(RECEIVER_TIMEOUT_MS) {
                    val app = context.applicationContext as PingMeeApp
                    // Recover expired local Focus runs first, before any remote sender-check work.
                    try {
                        FocusTimerStore.restoreActive(app)
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (failure: Exception) {
                        AppLog.w("BootReceiver", "restoreFocus", failure)
                        // Focus recovery must not prevent normal reminder restoration.
                    }
                    // Restore sender checks independently of normal reminder/permission recovery.
                    try {
                        app.prefs.settings.first().activeAuthId?.let { FamilySenderChecks.restore(app, it) }
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (failure: Exception) {
                        AppLog.w("BootReceiver", "restoreSenderChecks", failure)
                        // A sender-check failure must not prevent normal reminder restoration.
                    }
                    app.restoreAlarms()
                }
                if (completed == null) AppLog.w("BootReceiver", "restoreAlarms timed out", java.util.concurrent.TimeoutException())
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                AppLog.w("BootReceiver", "restoreAlarms", failure)
                // Prevent unhandled boot receiver crash.
            } finally {
                if (wakeLock?.isHeld == true) runCatching { wakeLock.release() }
                pending.finish()
            }
        }
    }

    companion object {
        private val ALLOWED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
    }
}
