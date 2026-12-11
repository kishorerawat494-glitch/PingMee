package com.pingmee.app.feature.family.push;

import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.family.alarm.FamilyPushSettings;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import com.pingmee.app.feature.family.alarm.FamilyRefreshJob;
import com.pingmee.app.feature.family.alarm.FamilyDeliveryPolicy;
import com.pingmee.app.feature.family.alarm.FamilyAlarmReceiver;

/**
 * Handles background FCM data messages for Family assignments when the app is closed or killed.
 * Registered only in the conditional `firebase` sourceSet when google-services.json is present.
 */
public final class FamilyMessagingService extends FirebaseMessagingService {
    private boolean optedIn(){if(!AuthGateway.STAGED_CLOUD_ENABLED)return false;try(AuthClose ignored=new AuthClose(this)){String owner=ignored.auth.utilityOwner();return FamilyDeliveryPolicy.registration(owner)&&FamilyPushSettings.consent(this,owner)!=null;}}
    private static final class AuthClose implements AutoCloseable {
        final AuthGateway auth;AuthClose(android.content.Context c){auth=new AuthGateway(c);}
        public void close(){auth.close();}
    }

    @Override
    public void onNewToken(String token) {
        super.onNewToken(token);
        if (!AuthGateway.STAGED_CLOUD_ENABLED || token == null || token.isEmpty()) return;
        try(AuthClose account=new AuthClose(this)){String owner=account.auth.utilityOwner();if(FamilyDeliveryPolicy.registration(owner))FamilyPushSettings.tokenChanged(this,owner);}
    }

    @Override
    public void onMessageReceived(RemoteMessage message) {
        super.onMessageReceived(message);
        // Data-only message is a wake-up signal, never a source of task content or permissions.
        if(optedIn()&&message!=null&&FamilyDeliveryPolicy.signal(message.getData()))requestPull();
    }
    @Override public void onDeletedMessages(){if(optedIn())requestPull();}
    private void requestPull(){
        FamilyAlarmReceiver.supersedePull(this);
        FamilyRefreshJob.enqueue(this);
    }
}
