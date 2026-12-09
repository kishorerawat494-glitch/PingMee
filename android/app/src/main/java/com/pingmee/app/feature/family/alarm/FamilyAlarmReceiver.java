package com.pingmee.app.feature.family.alarm;

import com.pingmee.app.R;
import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.family.data.FamilyGateway;
import com.pingmee.app.feature.home.MainActivity;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import java.io.IOException;
import java.time.Instant;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONObject;

/** Account-bound local family alarms and a durable, revision-guarded Done outbox. */
public final class FamilyAlarmReceiver extends BroadcastReceiver {
    private static final String FIRE="com.pingmee.app.FAMILY_FIRE", DONE="com.pingmee.app.FAMILY_DONE", SNOOZE="com.pingmee.app.FAMILY_SNOOZE";
    public static final String OPEN="com.pingmee.app.FAMILY_OPEN";
    private static final String OLD_CHANNEL="pingmee_family_v1",CHANNEL="pingmee_family_alarm_v2";
    private static final Object LOCK=new Object(),SYNC_LOCK=new Object();
    private static final java.util.concurrent.atomic.AtomicLong invalidation=new java.util.concurrent.atomic.AtomicLong();
    private static String owner(Context c){AuthGateway a=new AuthGateway(c.getApplicationContext());try{return a.familyOwner();}finally{a.close();}}
    private static boolean owned(Context c,JSONObject r){return r!=null&&FamilyDeliveryPolicy.owned(owner(c),r.optString("owner"));}
    private static SharedPreferences records(Context c){return c.getSharedPreferences("family-alarms-v1",Context.MODE_PRIVATE);}
    private static NotificationManager nm(Context c){return c.getSystemService(NotificationManager.class);}
    private static JSONObject row(Context c,String k){try{return new JSONObject(records(c).getString(k,""));}catch(Exception e){return null;}}
    private static String actionKey(String owner,String k){return "done:"+owner+":"+k;}
    private static String nonce(){return UUID.randomUUID().toString();}
    private static Uri uri(String k,String occurrence){return Uri.parse("pingmee-family://occurrence/"+k+"/"+occurrence);}
    private static String[] target(Uri u){
        if(u==null||!"pingmee-family".equals(u.getScheme())||!"occurrence".equals(u.getHost())||u.getEncodedQuery()!=null||u.getEncodedFragment()!=null)return null;
        var p=u.getPathSegments();if(p.size()!=2||!FamilyDeliveryPolicy.key(p.get(0))||!FamilyDeliveryPolicy.registration(p.get(1)))return null;
        return new String[]{p.get(0),p.get(1)};
    }
    private static JSONObject current(Context c,String[] t){if(t==null)return null;JSONObject r=row(c,t[0]);return owned(c,r)&&t[1].equals(r.optString("occurrence"))?r:null;}
    private static PendingIntent pending(Context c,String action,String k,String occurrence,int flags){
        return PendingIntent.getBroadcast(c,0,new Intent(c,FamilyAlarmReceiver.class).setAction(action).setData(uri(k,occurrence)),PendingIntent.FLAG_IMMUTABLE|flags);
    }
    private static void cancelIntents(Context c,String k,JSONObject r){cancelIntents(c,k,r,true);}
    private static void cancelIntents(Context c,String k,JSONObject r,boolean cancelNotification){
        AlarmManager alarms=c.getSystemService(AlarmManager.class);
        // Cancel the legacy pre-occurrence PendingIntent on an upgrade.
        PendingIntent legacy=PendingIntent.getBroadcast(c,0,new Intent(c,FamilyAlarmReceiver.class).setAction(FIRE).setData(Uri.parse("pingmee-family://due/"+k)),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_NO_CREATE);
        if(legacy!=null){if(alarms!=null)alarms.cancel(legacy);legacy.cancel();}
        if(r!=null&&FamilyDeliveryPolicy.registration(r.optString("occurrence")))for(String a:new String[]{FIRE,DONE,SNOOZE}){
            PendingIntent pi=pending(c,a,k,r.optString("occurrence"),PendingIntent.FLAG_NO_CREATE);
            if(pi!=null){if(FIRE.equals(a)&&alarms!=null)alarms.cancel(pi);pi.cancel();}
        }
        if(cancelNotification)nm(c).cancel(k,1);
    }
    private static void remove(Context c,String k){JSONObject r=row(c,k);records(c).edit().remove(k).commit();cancelIntents(c,k,r);}
    public static void clear(Context c){synchronized(LOCK){invalidation.incrementAndGet();for(String k:records(c).getAll().keySet())if(FamilyDeliveryPolicy.key(k))remove(c,k);}}
    public static void pruneOtherOwners(Context c){synchronized(LOCK){invalidation.incrementAndGet();for(String k:records(c).getAll().keySet())if(FamilyDeliveryPolicy.key(k)&&!owned(c,row(c,k)))remove(c,k);}}
    /** Only server-acknowledged task keys owned by the current account can be cleared. */
    public static void cancelAcknowledged(Context c,String account,JSONArray keys){if(keys==null)return;synchronized(LOCK){
        if(!FamilyDeliveryPolicy.owned(owner(c),account))return;
        invalidation.incrementAndGet(); // In-flight pre-acknowledgment snapshots must never restore a cancelled alarm.
        for(int i=0;i<keys.length();i++){String key=keys.optString(i,"");if(FamilyDeliveryPolicy.key(key)&&owned(c,row(c,key)))remove(c,key);}
    }}
    private static boolean allowed(Context c){
        NotificationManager manager=nm(c);if(manager==null||!manager.areNotificationsEnabled())return false;
        NotificationChannel old=manager.getNotificationChannel(OLD_CHANNEL);
        if(old!=null&&old.getImportance()==NotificationManager.IMPORTANCE_NONE)return false;
        if(manager.getNotificationChannel(CHANNEL)==null){
            NotificationChannel channel=new NotificationChannel(CHANNEL,"Family reminder alarms",NotificationManager.IMPORTANCE_HIGH);
            Uri sound=RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            // Do not circumvent an existing mute or custom sound choice.
            if(old!=null){Uri oldSound=old.getSound();if(oldSound==null||!oldSound.equals(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)))sound=oldSound;}
            channel.setSound(sound,new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            channel.enableVibration(old==null||old.shouldVibrate());channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);manager.createNotificationChannel(channel);
        }
        return manager.getNotificationChannel(CHANNEL).getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    private static boolean queue(Context c,String k,JSONObject r){
        try{
            AlarmManager manager=c.getSystemService(AlarmManager.class);if(manager==null||!FamilyDeliveryPolicy.registration(r.optString("occurrence")))return false;
            PendingIntent pi=pending(c,FIRE,k,r.optString("occurrence"),PendingIntent.FLAG_UPDATE_CURRENT);
            long due=Math.max(System.currentTimeMillis()+100,Math.max(r.getLong("trigger"),r.optLong("retryAt",0)));
            if(Build.VERSION.SDK_INT<31||manager.canScheduleExactAlarms())try{manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,due,pi);return true;}catch(SecurityException ignored){}
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,due,pi);return true;
        }catch(Exception ignored){return false;}
    }
    /** Upgrade old cached schedules without inventing a server ID or revision. */
    private static JSONObject upgrade(Context c,String k,JSONObject r)throws Exception{
        if(FamilyDeliveryPolicy.registration(r.optString("occurrence")))return r;
        cancelIntents(c,k,r);r.put("trigger",r.getLong("due")).put("occurrence",nonce());
        if(!records(c).edit().putString(k,r.toString()).commit())throw new IOException("storage");return r;
    }
    public static JSONArray refresh(Context c,FamilyGateway gateway)throws Exception{return refresh(c,gateway,()->false);}
    public static JSONArray refresh(Context c,FamilyGateway gateway,BooleanSupplier stopped)throws Exception{return refreshInternal(c,gateway,stopped,true);}
    public static void reconcile(Context c,FamilyGateway gateway,BooleanSupplier stopped)throws Exception{refreshInternal(c,gateway,stopped,false);}
    private static JSONArray refreshInternal(Context c,FamilyGateway gateway,BooleanSupplier externalStop,boolean history)throws Exception{
        synchronized(SYNC_LOCK){
            final long generation=invalidation.get();BooleanSupplier stopped=()->externalStop.getAsBoolean()||generation!=invalidation.get();
            if(stopped.getAsBoolean())throw new IOException("cancelled");
            // A durable Done must not depend on fetching a large/temporarily unavailable snapshot.
            String account=gateway.bind();
            if(!FamilyDeliveryPolicy.owned(owner(c),account))throw new IOException("unauthorized");
            boolean retry=false;
            for(Map.Entry<String,?> item:records(c).getAll().entrySet()){
                if(stopped.getAsBoolean())throw new IOException("cancelled");
                if(!item.getKey().startsWith("done:"+account+":"))continue;
                try{
                    JSONObject action=new JSONObject(item.getValue().toString());
                    if(!account.equals(action.optString("owner"))||!FamilyDeliveryPolicy.key(action.optString("task_key"))||!FamilyDeliveryPolicy.registration(action.optString("id"))||action.optLong("revision",0)<1)throw new IOException("invalid local action");
                    Object result=gateway.call("alarm_done",new JSONObject().put("id",action.getString("id")).put("task_key",action.getString("task_key")).put("revision",action.getLong("revision")));
                    if(!(result instanceof JSONObject ack)||!ack.optBoolean("ok",false)||!(ack.opt("applied") instanceof Boolean)||!FamilyDeliveryPolicy.owned(owner(c),account))throw new IOException("unacknowledged");
                    synchronized(LOCK){if(item.getValue().equals(records(c).getAll().get(item.getKey())))records(c).edit().remove(item.getKey()).commit();}
                }catch(Exception ignored){retry=true;}
            }
            JSONArray rows=alarmSnapshot(gateway,stopped);
            if(stopped.getAsBoolean())throw new IOException("cancelled");
            sync(c,gateway,rows,stopped);if(retry)throw new IOException("family action pending");
            if(!history)return rows;
            Object result=gateway.call("list_tasks",new JSONObject());if(!(result instanceof JSONArray list))throw new IOException("unavailable");return list;
        }
    }
    /** The UI history is capped; only the dedicated, fully fetched active snapshot is authoritative. */
    private static JSONArray alarmSnapshot(FamilyGateway gateway,BooleanSupplier stopped)throws Exception{
        JSONArray all=new JSONArray();String cursor="";Set<String> seen=new HashSet<>();
        for(int page=0;page<100;page++){
            if(stopped.getAsBoolean())throw new IOException("cancelled");
            JSONObject args=new JSONObject();if(!cursor.isEmpty())args.put("after_id",cursor);
            Object result=gateway.call("list_alarm_tasks",args);
            if(gateway.owner().isEmpty()||!(result instanceof JSONArray part)||part.length()>100)throw new IOException("invalid alarm page");
            for(int i=0;i<part.length();i++){
                JSONObject r=part.getJSONObject(i);String id=r.optString("id");
                if(!FamilyDeliveryPolicy.registration(id)||(!cursor.isEmpty()&&id.compareTo(cursor)<=0)||!seen.add(r.optString("task_key"))
                    ||!"received".equals(r.optString("direction"))||!"active".equals(r.optString("status")))throw new IOException("invalid alarm page");
                all.put(r);cursor=id;
            }
            if(part.length()<100)return all;
        }
        throw new IOException("alarm snapshot too large; no deletion performed");
    }
    private static boolean pendingDone(Context c,String account,String k,long revision){
        try{return new JSONObject(records(c).getString(actionKey(account,k),"")).optLong("revision",-1)==revision;}catch(Exception e){return false;}
    }
    private static void sync(Context c,FamilyGateway gateway,JSONArray rows,BooleanSupplier stopped)throws Exception{
        final String account=gateway.owner();if(account.isEmpty())throw new IOException("unauthorized");Set<String> present=new HashSet<>();
        // A malformed active record must not turn a failed response into an authoritative deletion.
        for(int i=0;i<rows.length();i++){
            JSONObject r=rows.getJSONObject(i);if(!"received".equals(r.optString("direction"))||!"active".equals(r.optString("status")))continue;
            if(!FamilyDeliveryPolicy.key(r.optString("task_key"))||!FamilyDeliveryPolicy.registration(r.optString("id"))||r.getLong("revision")<1||Instant.parse(r.getString("due_at")).toEpochMilli()<=0)throw new IOException("invalid family response");
        }
        boolean retry=false;
        for(int i=0;i<rows.length();i++){
            if(stopped.getAsBoolean())throw new IOException("cancelled");JSONObject r=rows.getJSONObject(i);
            if(!"received".equals(r.optString("direction"))||!"active".equals(r.optString("status")))continue;
            String k=r.getString("task_key");long due=Instant.parse(r.getString("due_at")).toEpochMilli(),revision=r.getLong("revision");present.add(k);String delivery=null;
            synchronized(LOCK){
                if(stopped.getAsBoolean()||!FamilyDeliveryPolicy.owned(owner(c),account))throw new IOException("cancelled");
                if(pendingDone(c,account,k,revision)){remove(c,k);continue;}
                JSONObject cached=row(c,k);boolean same=cached!=null&&FamilyDeliveryPolicy.sameOccurrence(account,cached.optString("owner"),due,cached.optLong("due",-1));
                if(!same&&cached!=null){remove(c,k);cached=null;}
                boolean alerts=allowed(c);
                if(!same&&due<=System.currentTimeMillis())delivery=alerts?"overdue":"alerts_off";
                else{
                    if(cached==null)cached=new JSONObject().put("owner",account).put("due",due).put("trigger",due).put("occurrence",nonce()).put("delivered",false).put("neverArmed",true);
                    else {
                        cached=upgrade(c,k,cached);
                        if(cached.optBoolean("posting")&&recoverPosted(c,k,cached)){
                            JSONObject recovered=row(c,k);if(recovered!=null)cached=recovered;
                        }
                    }
                    // Even with alerts disabled, persist the current revision and metadata.
                    if(cached.optLong("revision",-1)!=revision){
                        boolean delivered=cached.optBoolean("delivered");
                        cancelIntents(c,k,cached,!delivered||!alerts);
                        cached.put("occurrence",nonce()).put("notificationRefreshPending",delivered&&alerts)
                            .put("posting",false).put("postAttempts",0).put("retryAt",0L);
                    }
                    cached.put("title",r.getString("title")).put("id",r.getString("id")).put("revision",revision).put("time_zone",r.optString("time_zone","UTC"));
                    if(!alerts){
                        cancelIntents(c,k,cached);cached.put("notificationRefreshPending",false);
                        if(!records(c).edit().putString(k,cached.toString()).commit())retry=true;else delivery="alerts_off";
                    }else if(cached.optBoolean("neverArmed")&&due<=System.currentTimeMillis()&&!cached.optBoolean("delivered")){
                        // Do not ring a newly discovered reminder hours after permissions were disabled.
                        remove(c,k);delivery="overdue";
                    }else if(!records(c).edit().putString(k,cached.toString()).commit())retry=true;
                    else if(!cached.optBoolean("delivered")){
                        if(queue(c,k,cached)){
                            if(records(c).edit().putString(k,cached.put("neverArmed",false).toString()).commit())delivery="scheduled";else retry=true;
                        }else retry=true;
                    }else if(cached.optBoolean("notificationRefreshPending")){
                        // Replace an existing delivered notification's actions, not the audible occurrence.
                        // Dismissed notifications are never resurrected by a routine synchronization.
                        try{
                            if(notificationShowing(c,k))postAlert(c,k,cached,false);
                            if(!records(c).edit().putString(k,cached.put("notificationRefreshPending",false).toString()).commit())retry=true;
                        }catch(Exception ignored){retry=true;}
                    }
                }
            }
            if(delivery!=null&&!delivery.equals(r.optString("delivery"))&&!stopped.getAsBoolean())try{
                gateway.call("delivery",new JSONObject().put("id",r.getString("id")).put("task_key",k).put("revision",revision).put("delivery",delivery));r.put("delivery",delivery);
            }catch(Exception ignored){retry=true;}
        }
        synchronized(LOCK){if(stopped.getAsBoolean()||!FamilyDeliveryPolicy.owned(owner(c),account))throw new IOException("cancelled");for(String k:records(c).getAll().keySet())if(FamilyDeliveryPolicy.key(k)&&!present.contains(k))remove(c,k);}
        if(retry)throw new IOException("family reconcile pending");
    }
    /** Notification tap returns only the exact account-owned occurrence, even offline. */
    public static String openTarget(Context c,Uri u){synchronized(LOCK){String[] t=target(u);JSONObject r=current(c,t);if(r==null)return "";try{return new JSONObject().put("task_key",t[0]).put("id",r.optString("id")).put("title",r.getString("title")).put("due_at",Instant.ofEpochMilli(r.getLong("due")).toString()).put("time_zone",r.optString("time_zone","UTC")).put("direction","received").put("status","active").put("revision",r.optLong("revision",0)).put("delivery","scheduled").toString();}catch(Exception e){return "";}}}
    public static boolean validAlarm(Context c,Uri u){synchronized(LOCK){String[] t=target(u);JSONObject r=current(c,t);return r!=null&&recoverPosted(c,t[0],r);}}
    public static boolean canDone(Context c,Uri u){synchronized(LOCK){String[] t=target(u);JSONObject r=current(c,t);return r!=null&&recoverPosted(c,t[0],r)&&FamilyDeliveryPolicy.registration(r.optString("id"))&&r.optLong("revision",0)>0;}}
    public static boolean act(Context c,Uri u,boolean done){
        synchronized(LOCK){String[] t=target(u);JSONObject r=current(c,t);if(r==null||!recoverPosted(c,t[0],r))return false;String k=t[0];
            try{
                if(done){
                    if(!FamilyDeliveryPolicy.registration(r.optString("id"))||r.optLong("revision",0)<1)return false;
                    JSONObject mutation=new JSONObject().put("owner",r.getString("owner")).put("task_key",k).put("id",r.getString("id")).put("revision",r.getLong("revision"));
                    if(!records(c).edit().putString(actionKey(r.getString("owner"),k),mutation.toString()).remove(k).commit())return false;
                    cancelIntents(c,k,r);FamilyRefreshJob.enqueue(c);return true;
                }
                JSONObject next=new JSONObject(r.toString()).put("occurrence",nonce()).put("trigger",FamilyDeliveryPolicy.snoozeAt(System.currentTimeMillis())).put("delivered",false)
                    .put("posting",false).put("postAttempts",0).put("retryAt",0L);
                if(!records(c).edit().putString(k,next.toString()).commit())return false;
                if(!queue(c,k,next)){
                    if(!records(c).edit().putString(k,r.toString()).commit())FamilyRefreshJob.enqueue(c);
                    PendingIntent failed=pending(c,FIRE,k,next.optString("occurrence"),PendingIntent.FLAG_NO_CREATE);
                    if(failed!=null){AlarmManager manager=c.getSystemService(AlarmManager.class);if(manager!=null)manager.cancel(failed);failed.cancel();}
                    return false;
                }
                cancelIntents(c,k,r);return true;
            }catch(Exception ignored){return false;}
        }
    }
    /** Persist the posting phase, then acknowledge only after Android accepts the notification.
     * The watchdog recovers process death or a transient synchronous post failure without a hot loop.
     * Android notification posting and preference commits are not atomic: a notification dismissed
     * during that crash window can be retried once the watchdog fires. Same tag + onlyAlertOnce
     * suppresses repeat sound while the original notification is still present.
     */
    private static void cancelFire(Context c,String k,JSONObject r){
        PendingIntent pi=pending(c,FIRE,k,r.optString("occurrence"),PendingIntent.FLAG_NO_CREATE);
        AlarmManager manager=c.getSystemService(AlarmManager.class);
        if(pi!=null){if(manager!=null)manager.cancel(pi);pi.cancel();}
    }
    private static boolean finishPosted(Context c,String k,JSONObject r)throws Exception{
        JSONObject ack=new JSONObject(r.toString()).put("delivered",true).put("posting",false).put("retryAt",0L).put("postAttempts",0);
        if(!records(c).edit().putString(k,ack.toString()).commit())return false;
        cancelFire(c,k,r);return true;
    }
    private static boolean recoverPosted(Context c,String k,JSONObject r){
        if(r.optBoolean("delivered"))return true;
        if(!r.optBoolean("posting"))return false;
        try{
            if(!notificationShowing(c,k))return false;
            if(!finishPosted(c,k,r)){
                // Already visible: do not post again solely because the local acknowledgment failed.
                r.put("retryAt",System.currentTimeMillis()+30_000L);queue(c,k,r);
            }
            return true;
        }catch(Exception ignored){return false;}
    }
    private static void fire(Context c,Uri u){synchronized(LOCK){String[] t=target(u);JSONObject r=current(c,t);if(r==null||!allowed(c))return;String k=t[0];try{
        if(recoverPosted(c,k,r))return;
        long now=System.currentTimeMillis(),due=Math.max(r.getLong("trigger"),r.optLong("retryAt",0));
        if(!FamilyDeliveryPolicy.shouldDeliver(now,due,false)){queue(c,k,r);return;}
        long attempts=Math.max(0,Math.min(5,r.optLong("postAttempts",0)));
        long retryAt=now+Math.min(15*60_000L,30_000L*(1L<<attempts));
        r.put("posting",true).put("postAttempts",attempts+1).put("retryAt",retryAt);
        // Arm first: even a process death before the posting marker is persisted leaves a watchdog.
        queue(c,k,r);
        if(!records(c).edit().putString(k,r.toString()).commit())return;
        try{postAlert(c,k,r,true);}catch(RuntimeException failure){return;}
        finishPosted(c,k,r);
    }catch(Exception ignored){}}}
    private static boolean notificationShowing(Context c,String k){
        for(android.service.notification.StatusBarNotification n:nm(c).getActiveNotifications())if(n.getId()==1&&k.equals(n.getTag()))return true;
        return false;
    }
    private static void postAlert(Context c,String k,JSONObject r,boolean fullScreen){
        String occurrence=r.optString("occurrence");Uri u=uri(k,occurrence);
        PendingIntent tap=PendingIntent.getActivity(c,0,new Intent(c,MainActivity.class).setAction(OPEN).setData(u),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification redacted=new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.ic_notification).setContentTitle("PingMee").setContentText("Family reminder due").build();
        Notification.Builder alert=new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.ic_notification).setContentTitle(r.optString("title"))
            .setCategory(Notification.CATEGORY_ALARM).setAutoCancel(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(redacted).setContentIntent(tap);
        if(FamilyDeliveryPolicy.registration(r.optString("id"))&&r.optLong("revision",0)>0)alert.addAction(new Notification.Action.Builder(null,"Done",pending(c,DONE,k,occurrence,PendingIntent.FLAG_UPDATE_CURRENT)).build());
        alert.addAction(new Notification.Action.Builder(null,"Snooze 10 min",pending(c,SNOOZE,k,occurrence,PendingIntent.FLAG_UPDATE_CURRENT)).build());
        if(fullScreen&&(Build.VERSION.SDK_INT<34||nm(c).canUseFullScreenIntent()))alert.setFullScreenIntent(PendingIntent.getActivity(c,0,new Intent(c,FamilyAlarmActivity.class).setData(u),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT),true);
        nm(c).notify(k,1,alert.build());
    }
    @Override public void onReceive(Context c,Intent i){
        String action=i.getAction();if(FIRE.equals(action)){fire(c,i.getData());return;}if(DONE.equals(action)||SNOOZE.equals(action)){act(c,i.getData(),DONE.equals(action));return;}
        if(Intent.ACTION_BOOT_COMPLETED.equals(action)||Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)||Intent.ACTION_TIME_CHANGED.equals(action)||Intent.ACTION_TIMEZONE_CHANGED.equals(action)||"android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED".equals(action)){
            synchronized(LOCK){for(String k:records(c).getAll().keySet())if(FamilyDeliveryPolicy.key(k))try{
                JSONObject r=row(c,k);if(!owned(c,r)){remove(c,k);continue;}if(allowed(c)&&!r.optBoolean("delivered")&&(!r.optBoolean("neverArmed")||r.getLong("due")>System.currentTimeMillis()))queue(c,k,upgrade(c,k,r));
            }catch(Exception ignored){}}
            if(!owner(c).isEmpty())FamilyRefreshJob.enqueue(c);
        }
    }
}
