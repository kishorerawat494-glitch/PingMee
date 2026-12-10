package com.pingmee.app.feature.widget;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.SystemClock;
import android.widget.RemoteViews;
import com.pingmee.app.R;
import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.home.MainActivity;
import java.util.UUID;
/** Count-only widget. Never calls AuthGateway while holding the widget lock. */
public class ProductivityWidget extends AppWidgetProvider {
    private static final String EXPIRE="com.pingmee.app.WIDGET_EXPIRE", NAV="com.pingmee.app.WIDGET_NAV";
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("ws08-widget-snapshot",Context.MODE_PRIVATE);}
    private static String boot(Context c){try{return Integer.toString(android.provider.Settings.Global.getInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT));}catch(Exception ignored){return "";}}
    // WS03 changes this binding atomically with account changes. Read the binding without entering auth locks.
    private static String binding(Context c){return c.getSharedPreferences("remindai-account",Context.MODE_PRIVATE).getString("profile-binding","");}
    private static String currentOwner(Context c){AuthGateway auth=new AuthGateway(c);try{return auth.utilityOwner();}catch(Exception ignored){return "";}finally{auth.close();}}
    static boolean installed(Context c){AppWidgetManager m=AppWidgetManager.getInstance(c);for(Class<?> provider:new Class<?>[]{ProductivityWidget.class,UpcomingRemindersWidget.class,TodayTasksWidget.class})if(m.getAppWidgetIds(new ComponentName(c,provider)).length>0)return true;return false;}
    static synchronized void publishBound(Context c,String owner,String expectedBinding,int upcoming,int today,long refreshAfter,long generation){
        if(!WidgetLifecycle.isLatest(generation))return;
        if(WidgetLifecycle.privacy(c)||!WidgetPolicy.mayPublish(owner,owner,false,true)||!WidgetPolicy.tokenMatches(expectedBinding,binding(c))){clear(c);return;}
        String boot=boot(c);if(boot.isEmpty()){clear(c);return;}
        String token=snapshotVisible(c,owner)?prefs(c).getString("token",""):UUID.randomUUID().toString();
        if(!prefs(c).edit().clear().putString("owner",owner).putString("binding",expectedBinding).putString("boot",boot).putString("token",token).putBoolean("allowed",true).putInt("upcoming",Math.max(0,upcoming)).putInt("today",Math.max(0,today)).putLong("created",System.currentTimeMillis()).putLong("elapsed",SystemClock.elapsedRealtime()).putString("day",java.time.LocalDate.now().toString()).commit()){clear(c);return;}
        if(!WidgetLifecycle.isLatest(generation)||WidgetLifecycle.privacy(c)||!WidgetPolicy.tokenMatches(expectedBinding,binding(c))){clear(c);return;}
        scheduleExpiry(c,refreshAfter);renderAll(c,owner);
    }
    private static PendingIntent expiry(Context c){return PendingIntent.getBroadcast(c,8,new Intent(c,ProductivityWidget.class).setAction(EXPIRE),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    private static void scheduleExpiry(Context c,long delay){AlarmManager a=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);if(a!=null)try{a.set(AlarmManager.ELAPSED_REALTIME,SystemClock.elapsedRealtime()+Math.min(WidgetPolicy.TTL,Math.max(1000,delay)),expiry(c));}catch(RuntimeException ignored){}}
    /** Safe even during WS03 account commit: no auth or database reads, and always renders redacted. */
    public static synchronized void clear(Context c){prefs(c).edit().clear().commit();AlarmManager a=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);if(a!=null)try{a.cancel(expiry(c));}catch(RuntimeException ignored){}try{renderAll(c,"");}catch(RuntimeException ignored){}}
    @Override public void onReceive(Context c,Intent i){if(EXPIRE.equals(i.getAction())||AppWidgetManager.ACTION_APPWIDGET_UPDATE.equals(i.getAction())){final android.content.BroadcastReceiver.PendingResult result=goAsync();WidgetLifecycle.refreshFromStore(c,()->{if(result!=null)result.finish();});return;}super.onReceive(c,i);}
    public static synchronized void invalidateIfChanged(Context c,String owner,boolean privacy){if(prefs(c).getBoolean("allowed",false)&&(privacy||!snapshotVisible(c,owner)))clear(c);}
    private static void renderAll(Context c,String verifiedOwner){AppWidgetManager m=AppWidgetManager.getInstance(c);for(ProductivityWidget provider:new ProductivityWidget[]{new ProductivityWidget(),new UpcomingRemindersWidget(),new TodayTasksWidget()})provider.renderIds(c,m,m.getAppWidgetIds(new ComponentName(c,provider.getClass())),verifiedOwner);}
    protected int layout(){return R.layout.ws08_productivity_widget;}
    private static boolean snapshotVisible(Context c,String owner){SharedPreferences p=prefs(c);return !WidgetLifecycle.privacy(c)&&WidgetPolicy.tokenMatches(binding(c),p.getString("binding",""))&&WidgetPolicy.sameBoot(boot(c),p.getString("boot",""))&&WidgetPolicy.visible(owner,p.getString("owner",""),!p.getBoolean("allowed",false),System.currentTimeMillis(),p.getLong("created",0))&&WidgetPolicy.freshElapsed(SystemClock.elapsedRealtime(),p.getLong("elapsed",-1))&&java.time.LocalDate.now().toString().equals(p.getString("day",""));}
    public static boolean authorizeNavigation(Context c,String owner,String target,String token){String live=currentOwner(c);synchronized(ProductivityWidget.class){return owner.equals(live)&&snapshotVisible(c,owner)&&WidgetPolicy.navigationAllowed(owner,target)&&WidgetPolicy.tokenMatches(token,prefs(c).getString("token",""));}}
    @Override public void onUpdate(Context c,AppWidgetManager m,int[] ids){WidgetLifecycle.refreshFromStore(c);}
    @Override public void onDisabled(Context c){if(!installed(c))WidgetLifecycle.invalidate(c);}
    private void renderIds(Context c,AppWidgetManager m,int[] ids,String owner){
        SharedPreferences p=prefs(c);boolean visible=snapshotVisible(c,owner);String token=visible?p.getString("token",""):"";
        Context copy=com.pingmee.app.ui.AppLocale.context(c);
        for(int id:ids){RemoteViews v=new RemoteViews(c.getPackageName(),layout());
            v.setTextViewText(R.id.pm_widget_brand,copy.getString(R.string.app_name));
            v.setTextViewText(R.id.pm_widget_upcoming_label,copy.getString(R.string.pm_upcoming_reminders));
            v.setTextViewText(R.id.pm_widget_today_label,copy.getString(R.string.pm_today_s_tasks));
            v.setTextViewText(R.id.ws08_add,copy.getString(R.string.pm_add_reminder));
            v.setTextViewText(R.id.ws08_upcoming,countText(copy,visible,p.getInt("upcoming",0)));
            v.setTextViewText(R.id.ws08_today,countText(copy,visible,p.getInt("today",0)));
            v.setOnClickPendingIntent(R.id.ws08_upcoming,open(c,1,"Tasks",token));v.setOnClickPendingIntent(R.id.ws08_today,open(c,2,"Today",token));v.setOnClickPendingIntent(R.id.ws08_add,open(c,3,"QuickAdd",token));m.updateAppWidget(id,v);}
    }
    private static String countText(Context c,boolean visible,int count){
        if(!visible)return c.getString(R.string.pm_open_pingmee);
        return java.text.NumberFormat.getIntegerInstance(com.pingmee.app.ui.AppLocale.locale(c)).format(Math.max(0,count));
    }
    private PendingIntent open(Context c,int code,String screen,String token){Intent i=new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);if(!token.isEmpty())i.setAction(NAV).setData(Uri.parse("pingmee-widget://action/"+token+"/"+code)).putExtra("ws08_screen",screen).putExtra("ws08_token",token);return PendingIntent.getActivity(c,code,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
}
