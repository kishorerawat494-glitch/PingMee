package com.pingmee.app.feature.widget;
import android.content.Context;
import java.time.*;
import java.util.ArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicLong;
import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.reminder.data.ReminderStore;
/** Read verified WS01 owner rows in a serial worker; redact synchronously at session/privacy boundaries. */
public final class WidgetLifecycle {
    private static final String POLICY="ws08-widget-policy";
    private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
    private static final AtomicLong GENERATION=new AtomicLong();
    private WidgetLifecycle(){}
    static boolean isLatest(long value){return GENERATION.get()==value;}
    public static void setPrivacy(Context c,boolean privacy){
        if(!c.getSharedPreferences(POLICY,Context.MODE_PRIVATE).edit().putBoolean("privacy",privacy).commit()||privacy){invalidate(c);return;}
        refreshFromStore(c);
    }
    static boolean privacy(Context c){return c.getSharedPreferences(POLICY,Context.MODE_PRIVATE).getBoolean("privacy",true);}
    public static void refreshFromStore(Context context){refreshFromStore(context,()->{});}
    public static void refreshFromStore(Context context,Runnable finished){
        Context c=context.getApplicationContext();long generation=GENERATION.incrementAndGet();
        if(!canRefresh(c)){finished.run();return;}
        WORK.execute(()->{
            try{publishFromStore(c,generation);}
            finally{finished.run();}
        });
    }
    /** For system-broadcast reconciliation that already runs on a worker. */
    public static void refreshFromStoreNow(Context context){
        Context c=context.getApplicationContext();long generation=GENERATION.incrementAndGet();
        if(canRefresh(c))publishFromStore(c,generation);
    }
    private static boolean canRefresh(Context c){
        try{
            if(privacy(c)||!ProductivityWidget.installed(c)){ProductivityWidget.clear(c);return false;}
            return true;
        }catch(RuntimeException e){invalidate(c);return false;}
    }
    private static void publishFromStore(Context c,long generation){
        if(!isLatest(generation))return;
        try(ReminderStore store=new ReminderStore(c)){
            AuthGateway auth=new AuthGateway(c);
            try{
                String owner=auth.utilityOwner(), binding=auth.sessionBinding();
                if(binding.isEmpty()||!WidgetPolicy.mayPublish(owner,store.currentOwner(),false,true)){if(isLatest(generation))invalidate(c);return;}
                ArrayList<WidgetPolicy.Row> rows=new ArrayList<>();
                for(ReminderStore.Reminder row:store.all())rows.add(new WidgetPolicy.Row(row.owner,row.due(),"done".equals(row.state()),!row.eventType.isEmpty()));
                if(!isLatest(generation))return;
                if(!owner.equals(store.currentOwner())||!owner.equals(auth.utilityOwner())||!binding.equals(auth.sessionBinding())||privacy(c)){if(isLatest(generation))invalidate(c);return;}
                long now=System.currentTimeMillis();ZoneId zone=ZoneId.systemDefault();
                int[] counts=WidgetPolicy.counts(owner,rows,now,zone);
                if(counts==null){if(isLatest(generation))invalidate(c);return;}
                long next=Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
                for(WidgetPolicy.Row row:rows)if(!row.done&&row.due>=now)next=Math.min(next,row.due+1000L);
                ProductivityWidget.publishBound(c,owner,binding,counts[0],counts[1],next-now,generation);
            }finally{auth.close();}
        }catch(RuntimeException e){if(isLatest(generation))invalidate(c);}
    }
    public static void invalidate(Context c){GENERATION.incrementAndGet();try{ProductivityWidget.clear(c);}catch(RuntimeException ignored){}}
}
