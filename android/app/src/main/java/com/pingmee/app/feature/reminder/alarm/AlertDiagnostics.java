package com.pingmee.app.feature.reminder.alarm;



import com.pingmee.app.R;
import com.pingmee.app.feature.reminder.data.NativeCopy;
import android.app.*;
import android.content.Context;
import android.os.PowerManager;
import android.text.format.DateFormat;
import org.json.JSONArray;
import org.json.JSONObject;

public final class AlertDiagnostics {
    private static final String PREFS="local-alert-diagnostics";
    private static final int MAX=12;
    private static JSONArray read(Context c){
        try{return new JSONArray(c.getSharedPreferences(PREFS,0).getString("recent","[]"));}
        catch(Exception ignored){return new JSONArray();}
    }
    public static synchronized void record(Context c,String stage,long due) {
        try {
            JSONArray old=read(c), updated=new JSONArray();
            long now=System.currentTimeMillis();
            JSONObject last=old.optJSONObject(old.length()-1);
            if(last!=null&&stage.equals(last.optString("stage"))&&due==last.optLong("due")&&now-last.optLong("at")<1500) return;
            for(int i=Math.max(0,old.length()-MAX+1);i<old.length();i++)updated.put(old.get(i));
            updated.put(new JSONObject().put("at",now).put("due",due).put("stage",stage));
            c.getSharedPreferences(PREFS,0).edit().putString("recent",updated.toString()).commit();
        } catch(Exception ignored) {} // Diagnostics must not change alarm behavior.
    }
    public static void show(Activity activity){
        Context c=activity;
        PowerManager p=c.getSystemService(PowerManager.class);
        StringBuilder body=new StringBuilder();
        body.append(copy(c,"Exact timing: ","सटीक समय: ","Точное время: "))
            .append(state(c,AlertEngine.exact(c))).append('\n');
        body.append(copy(c,"Notifications: ","नोटिफिकेशन: ","Уведомления: "))
            .append(state(c,c.getSystemService(NotificationManager.class).areNotificationsEnabled())).append('\n');
        NotificationManager manager=c.getSystemService(NotificationManager.class);
        AlertEngine.channel(c);AlarmMode.channel(c);
        body.append(copy(c,"Reminder channel: ","रिमाइंडर चैनल: ","Канал напоминаний: "))
            .append(channelState(c,manager.getNotificationChannel(AlertEngine.CHANNEL),false)).append('\n');
        body.append(copy(c,"Alarm tone channel: ","अलार्म टोन चैनल: ","Канал будильника: "))
            .append(channelState(c,manager.getNotificationChannel(AlarmMode.CHANNEL),true)).append('\n');
        body.append(copy(c,"Full-screen alarms: ","फुल-स्क्रीन अलार्म: ","Полноэкранный будильник: "))
            .append(state(c,AlarmMode.fullScreenAllowed(c))).append('\n');
        android.media.AudioManager audio=c.getSystemService(android.media.AudioManager.class);
        if(audio!=null)body.append(copy(c,"Alarm volume: ","अलार्म आवाज़: ","Громкость будильника: "))
            .append(audio.getStreamVolume(android.media.AudioManager.STREAM_ALARM)).append('/')
            .append(audio.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM)).append('\n');
        body.append(copy(c,"Battery Saver: ","बैटरी सेवर: ","Экономия заряда: "))
            .append(state(c,p!=null&&p.isPowerSaveMode())).append("\n\n");
        JSONArray rows=read(c);
        if(rows.length()==0)body.append(copy(c,"No alarm activity yet.","अभी कोई अलार्म गतिविधि नहीं।","Пока нет событий."));
        for(int i=rows.length()-1;i>=0;i--){
            JSONObject r=rows.optJSONObject(i); if(r==null)continue;
            body.append(time(c,r.optLong("at"))).append(" · ").append(label(c,r.optString("stage")));
            body.append(" (").append(copy(c,"due ","समय ","срок ")).append(time(c,r.optLong("due"))).append(")\n");
        }
        new AlertDialog.Builder(activity).setTitle(copy(c,"Alarm diagnostics","अलार्म की जाँच","Диагностика будильника"))
            .setMessage(body.toString().trim())
            .setNeutralButton(copy(c,"Alarm sound settings","अलार्म ध्वनि सेटिंग्स","Настройки звука"),(dialog,which)->{
                try{activity.startActivity(new android.content.Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,c.getPackageName())
                    .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID,AlarmMode.CHANNEL));}
                catch(RuntimeException ignored){}
            }).setPositiveButton(android.R.string.ok,null).show();
    }
    private static String channelState(Context c,NotificationChannel channel,boolean tone){
        if(channel==null||channel.getImportance()==NotificationManager.IMPORTANCE_NONE)
            return copy(c,"Blocked","बंद","Заблокирован");
        if(tone&&channel.getSound()==null)
            return copy(c,"Silent tone; check channel settings","टोन बंद; चैनल सेटिंग जाँचें","Без звука; проверьте настройки");
        if(channel.getImportance()<NotificationManager.IMPORTANCE_HIGH)
            return copy(c,"Low importance","कम प्राथमिकता","Низкая важность");
        return copy(c,"Enabled","चालू","Включен");
    }
    private static String time(Context c,long at){return DateFormat.getTimeFormat(c).format(new java.util.Date(at));}
    private static String state(Context c,boolean on){return on?copy(c,"On","चालू","Вкл."):copy(c,"Off","बंद","Выкл.");}
    private static String label(Context c,String code){return switch(code){
        case "clock" -> copy(c,"Alarm clock scheduled","अलार्म तय हुआ","Будильник запланирован");
        case "exact" -> copy(c,"Timed alert scheduled","अलर्ट तय हुआ","Точное напоминание запланировано");
        case "inexact" -> copy(c,"Scheduled; may arrive late","तय हुआ; देर हो सकती है","Запланировано; возможна задержка");
        case "fired" -> copy(c,"Android triggered alarm","Android ने अलार्म भेजा","Android запустил будильник");
        case "posted" -> copy(c,"Notification posted","नोटिफिकेशन भेजा गया","Уведомление отправлено");
        case "blocked" -> copy(c,"Notifications blocked","नोटिफिकेशन बंद हैं","Уведомления заблокированы");
        case "missed" -> copy(c,"Missed alert","छूटा अलर्ट","Пропущенное уведомление");
        case "failed" -> copy(c,"Could not schedule alarm","अलार्म तय नहीं हो सका","Не удалось запланировать будильник");
        default -> copy(c,"Alarm activity","अलार्म गतिविधि","Событие будильника");
    };}
    public static String copy(Context c,String en,String hi,String ru){return switch(NativeCopy.language(c)){case "hi" -> hi; case "ru" -> ru; default -> en;};}
}
