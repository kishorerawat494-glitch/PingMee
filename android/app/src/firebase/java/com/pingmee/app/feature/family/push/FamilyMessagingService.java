package com.pingmee.app.feature.family.push;

import android.util.Log;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import com.pingmee.app.feature.family.alarm.FamilyAlarmReceiver;

/**
 * Handles background FCM data messages for Family assignments when the app is closed or killed.
 * Registered only in the conditional `firebase` sourceSet when google-services.json is present.
 */
public final class FamilyMessagingService extends FirebaseMessagingService {
    private static final String TAG = "PingMeeFamilyPush";

    @Override
    public void onNewToken(String token) {
        super.onNewToken(token);
        if (token == null || token.isEmpty()) return;
        // Opt-in is enforced via firebase_messaging_auto_init_enabled=false;
        // token refresh only fires after the user explicitly enables Family messaging.
        Log.d(TAG, "FCM token refreshed for opted-in Family user");
    }

    @Override
    public void onMessageReceived(RemoteMessage message) {
        super.onMessageReceived(message);
        if (message == null || message.getData().isEmpty()) return;
        // Trigger FamilyAlarmReceiver reconcile/sync on background thread
        try {
            android.content.Intent syncIntent = new android.content.Intent(this, FamilyAlarmReceiver.class)
                    .setAction(android.content.Intent.ACTION_TIME_CHANGED);
            sendBroadcast(syncIntent);
        } catch (Exception e) {
            Log.w(TAG, "Failed to dispatch family background alarm sync", e);
        }
    }
}
