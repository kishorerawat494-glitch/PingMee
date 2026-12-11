package com.pingmee.app.feature.reminder.alarm;

import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.Intent;
import android.util.Log;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Local reconciliation only. Network refreshes are delegated to Android jobs. */
public final class AlarmReconciliationBroadcast {
    private static final String TAG = "PingMeeAlarmRecovery";
    private static final ThreadPoolExecutor EXECUTOR = new ThreadPoolExecutor(
        1, 1, 30L, TimeUnit.SECONDS, new ArrayBlockingQueue<>(16),
        work -> new Thread(work, "PingMee-AlarmRecovery"));

    static { EXECUTOR.allowCoreThreadTimeOut(true); }

    private AlarmReconciliationBroadcast() {}

    public static boolean matches(String action) {
        return Intent.ACTION_BOOT_COMPLETED.equals(action)
            || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
            || Intent.ACTION_TIME_CHANGED.equals(action)
            || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
            || AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED.equals(action);
    }

    public static void dispatch(BroadcastReceiver.PendingResult result, Runnable reconcile) {
        boolean submitted = false;
        try {
            EXECUTOR.execute(() -> {
                try {
                    reconcile.run();
                } catch (RuntimeException failure) {
                    Log.w(TAG, "Local alarm reconciliation failed: " + failure.getClass().getSimpleName());
                } finally {
                    if (result != null) result.finish();
                }
            });
            submitted = true;
        } catch (RejectedExecutionException busy) {
            // Already-queued system passes (and startup/resume) retry from current persisted state.
            Log.w(TAG, "Alarm reconciliation queue is full");
        } finally {
            if (!submitted && result != null) result.finish();
        }
    }
}
