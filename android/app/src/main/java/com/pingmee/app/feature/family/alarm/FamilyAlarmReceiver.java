package com.pingmee.app.feature.family.alarm;



import com.pingmee.app.R;
import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.reminder.data.NativeCopy;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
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
import android.net.Uri;
import android.os.Build;
import java.time.Instant;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** Separate from personal tasks so assignment data is never exported as personal backup. */
public final class FamilyAlarmReceiver extends BroadcastReceiver {
    public static final String OPEN="com.pingmee.app.FAMILY_OPEN";
    private static final String FIRE="com.pingmee.app.FAMILY_FIRE",CHANNEL="pingmee_family_due_v2",LEGACY_CHANNEL="pingmee_family_v1";
    private static final String EXACT_PERMISSION_CHANGED="android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED";
    private static final Object LOCK=new Object();
    private static SharedPreferences records(Context c){return c.getSharedPreferences("family-alarms-v1",Context.MODE_PRIVATE);}
    private static NotificationManager notificationManager(Context c){return c.getSystemService(NotificationManager.class);}
    private static PendingIntent alarmIntent(Context c,String k,int flags){
        return PendingIntent.getBroadcast(c,0,new Intent(c,FamilyAlarmReceiver.class).setAction(FIRE)
          .setData(Uri.parse("pingmee-family://due/"+k)),PendingIntent.FLAG_IMMUTABLE|flags);
    }
    private static void remove(Context c,String k){
        records(c).edit().remove(k).commit();
        PendingIntent pending=alarmIntent(c,k,PendingIntent.FLAG_NO_CREATE);
        if(pending!=null){c.getSystemService(AlarmManager.class).cancel(pending);pending.cancel();}
        notificationManager(c).cancel(k,1);
    }
    public static void clear(Context c){
        synchronized(LOCK){for(String k:records(c).getAll().keySet())if(k.matches("[0-9a-f]{64}"))remove(c,k);}
    }
    public static String target(Intent i){
        Uri uri=i==null?null:i.getData();
        if(uri==null||!OPEN.equals(i.getAction())||!"pingmee-family".equals(uri.getScheme())
            ||!"task".equals(uri.getAuthority())||uri.getEncodedQuery()!=null||uri.getEncodedFragment()!=null)return "";
        String key=uri.getLastPathSegment();
        return key!=null&&key.matches("[0-9a-f]{64}")&&("/"+key).equals(uri.getEncodedPath())?key:"";
    }
    public static PendingIntent open(Context c,String key){
        Intent i=new Intent(c,MainActivity.class).setAction(OPEN)
            .setData(Uri.parse("pingmee-family://task/"+key))
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c,0,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    private static boolean allowed(Context c){
        NotificationManager nm=notificationManager(c);
        // Respect an explicit block on the old channel after upgrade.
        NotificationChannel previous=nm.getNotificationChannel(LEGACY_CHANNEL);
        if(previous!=null&&previous.getImportance()==NotificationManager.IMPORTANCE_NONE)return false;
        NotificationChannel channel=new NotificationChannel(CHANNEL,NativeCopy.text(c,"Family reminders"),NotificationManager.IMPORTANCE_HIGH);
        channel.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        channel.enableVibration(true);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        nm.createNotificationChannel(channel);
        return nm.areNotificationsEnabled()&&nm.getNotificationChannel(CHANNEL).getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    private static boolean queue(Context c,String k,long due){
        try{
            AlarmManager manager=c.getSystemService(AlarmManager.class);
            PendingIntent intent=alarmIntent(c,k,PendingIntent.FLAG_UPDATE_CURRENT);
            if(Build.VERSION.SDK_INT<31||manager.canScheduleExactAlarms()){
                try{manager.setAlarmClock(new AlarmManager.AlarmClockInfo(due,open(c,k)),intent);return true;}
                catch(SecurityException ignored){
                    try{manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,due,intent);return true;}
                    catch(SecurityException denied){}
                }
            }
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,due,intent);return true;
        }catch(RuntimeException ignored){return false;}
    }
    public static void sync(Context c,FamilyGateway gateway,JSONArray rows,String owner){
        if(owner.isEmpty()||!owner.equals(new AuthGateway(c).backupOwner()))return;
        Set<String> present=new HashSet<>();
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row==null||!"received".equals(row.optString("direction"))||!"active".equals(row.optString("status")))continue;
            String k=row.optString("task_key");
            if(!k.matches("[0-9a-f]{64}"))continue;
            present.add(k);
            try{
                long due=Instant.parse(row.getString("due_at")).toEpochMilli();
                String delivery;
                synchronized(LOCK){
                    if(!owner.equals(new AuthGateway(c).backupOwner()))return;
                    if(due<=System.currentTimeMillis()){
                        // Do not clear a notification already posted for this reminder.
                        delivery="scheduled".equals(row.optString("delivery"))?null:"overdue";
                    }else if(!allowed(c)){
                        remove(c,k);delivery="alerts_off";
                    }else{
                        boolean stored=records(c).edit().putString(k,new JSONObject().put("due",due).put("title",row.getString("title")).put("owner",owner).toString()).commit();
                        delivery=stored&&queue(c,k,due)?"scheduled":null;
                    }
                }
                if(delivery!=null&&!delivery.equals(row.optString("delivery"))){
                    JSONObject ack=new JSONObject().put("id",row.getString("id")).put("task_key",k)
                        .put("revision",row.getInt("revision")).put("delivery",delivery);
                    gateway.call("delivery",ack);
                    row.put("delivery",delivery);
                }
            }catch(Exception ignored){}
        }
        synchronized(LOCK){
            if(owner.equals(new AuthGateway(c).backupOwner()))
                for(String k:records(c).getAll().keySet())if(k.matches("[0-9a-f]{64}")&&!present.contains(k))remove(c,k);
        }
    }
    @Override public void onReceive(Context c,Intent i){
        synchronized(LOCK){
            if(FIRE.equals(i.getAction())){
                String k=i.getData()==null?"":i.getData().getLastPathSegment();
                if(k==null||!k.matches("[0-9a-f]{64}"))return;
                try{
                    String saved=records(c).getString(k,"");if(saved.isEmpty()||!allowed(c))return;
                    JSONObject value=new JSONObject(saved);long due=value.getLong("due");
                    String owner=value.optString("owner");
                    if(owner.isEmpty()||!owner.equals(new AuthGateway(c).backupOwner())){remove(c,k);return;}
                    if(System.currentTimeMillis()+900L<due){queue(c,k,due);return;}
                    PendingIntent tap=open(c,k);
                    Notification redacted=new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.ic_notification)
                      .setContentTitle("PingMee").setContentText(NativeCopy.text(c,"Family reminder")).build();
                    Notification alert=new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.ic_notification)
                      .setContentTitle(value.getString("title")).setCategory(Notification.CATEGORY_ALARM)
                      .setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(redacted)
                      .setContentIntent(tap).build();
                    notificationManager(c).notify(k,1,alert);
                }catch(Exception ignored){}
            }else if(Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())||Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())||Intent.ACTION_TIME_CHANGED.equals(i.getAction())||Intent.ACTION_TIMEZONE_CHANGED.equals(i.getAction())||EXACT_PERMISSION_CHANGED.equals(i.getAction())){
                if(!allowed(c))return;
                String owner=new AuthGateway(c).backupOwner();
                if(owner.isEmpty())return;
                for(Map.Entry<String,?> e:records(c).getAll().entrySet()){
                    if(!e.getKey().matches("[0-9a-f]{64}"))continue;
                    try{
                        JSONObject value=new JSONObject(e.getValue().toString());
                        if(!owner.equals(value.optString("owner")))continue;
                        long due=value.getLong("due");
                        if(due>System.currentTimeMillis())queue(c,e.getKey(),due);
                    }catch(Exception ignored){}
                }
            }
        }
    }
}
