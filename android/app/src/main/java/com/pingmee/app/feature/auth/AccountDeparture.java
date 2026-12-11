package com.pingmee.app.feature.auth;

import android.content.Context;
import android.content.SharedPreferences;
import com.pingmee.app.feature.family.alarm.FamilyPushSettings;
import com.pingmee.app.feature.reminder.alarm.AlertEngine;
import com.pingmee.app.feature.reminder.data.ReminderStore;
import java.io.File;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Resume-safe cleanup of device deliveries and ephemeral files, never of account data. */
public final class AccountDeparture {
    private static final String BOUNDARY="departure-cleanup-boundary";
    private static final ThreadPoolExecutor worker=new ThreadPoolExecutor(0,1,15,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(1),new ThreadPoolExecutor.DiscardPolicy());
    private AccountDeparture(){}
    public static void enqueue(Context context){
        Context app=context.getApplicationContext();
        SharedPreferences prefs=app.getSharedPreferences("remindai-account",Context.MODE_PRIVATE);
        if(!prefs.contains(BOUNDARY))return;
        worker.execute(()->run(app,prefs));
    }
    private static final ThreadPoolExecutor proofWorker=new ThreadPoolExecutor(0,1,15,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(1),new ThreadPoolExecutor.DiscardPolicy());
    public static void checkPurges(Context context){
        Context app=context.getApplicationContext();
        proofWorker.execute(()->{
            AuthGateway auth=new AuthGateway(app);
            try{auth.reconcileConfirmedPurges();}catch(Exception retryLater){
                // Never treat a failed request (including HTTP 401) as proof.
            }finally{auth.close();}
        });
    }
    private static void run(Context app,SharedPreferences prefs){
        String generation=prefs.getString(BOUNDARY,"");
        if(generation.isEmpty())return;
        try{
            long boundary=DepartureCleanupPolicy.boundary(generation);
            try(ReminderStore db=new ReminderStore(app)){
                // SQLite provisional/confirmed alarm rows are retained until cancellation completes;
                // boot and resume reconciliation retry an interrupted scan.
                AlertEngine.suspendInactive(app,db);
                com.pingmee.app.feature.family.alarm.FamilyAlarmReceiver.pruneOtherOwners(app);
                // This records owner-bound pending revocations and forces FCM token rotation
                // before the next account can register. No old bearer token is persisted.
                AuthGateway auth=new AuthGateway(app);
                try{if(!FamilyPushSettings.refresh(app,auth))return;}finally{auth.close();}
            }
            File[] transientPhotos=app.getCacheDir().listFiles();
            if(transientPhotos!=null)for(File file:transientPhotos){
                if(DepartureCleanupPolicy.transientPhoto(file.getName(),file.lastModified(),boundary)&&!file.delete()&&file.exists())return;
            }
            synchronized(AuthSessionGate.LOCK){
                if(DepartureCleanupPolicy.mayAcknowledge(generation,prefs.getString(BOUNDARY,"")))prefs.edit().remove(BOUNDARY).commit();
            }
        }catch(RuntimeException deferred){
            android.util.Log.w("PingMeeAlerts","Account departure cleanup pending");
        }
    }
}
