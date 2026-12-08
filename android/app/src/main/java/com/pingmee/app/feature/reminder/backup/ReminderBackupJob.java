package com.pingmee.app.feature.reminder.backup;


import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.reminder.alarm.AlertEngine;
import com.pingmee.app.feature.reminder.data.ReminderStore;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/** A single persistent background retry. No foreground service, notification, or exact alarm. */
public final class ReminderBackupJob extends JobService {
    private static final int JOB_ID=0x504d5359;
    private static final Object SCHEDULE_LOCK=new Object();
    private Run current;
    private static final class Run {
        final JobParameters params;
        final String generation;
        final AtomicBoolean stopped=new AtomicBoolean();
        Run(JobParameters params,String generation){this.params=params;this.generation=generation;}
    }
    private static SharedPreferences prefs(Context context){return context.getSharedPreferences(ReminderBackup.PREFS,Context.MODE_PRIVATE);}
    public static boolean online(Context context){
        try{
            ConnectivityManager manager=context.getSystemService(ConnectivityManager.class);
            Network network=manager==null?null:manager.getActiveNetwork();
            NetworkCapabilities caps=network==null?null:manager.getNetworkCapabilities(network);
            return caps!=null&&caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        }catch(RuntimeException ignored){return false;}
    }
    public static void enqueueChange(Context context){
        try{
            SharedPreferences p=prefs(context);
            if(!p.getBoolean("enabled",false)&&p.getString("consent","").isEmpty())return;
            p.edit().putString("generation",UUID.randomUUID().toString()).apply();
            enqueue(context);
        }catch(RuntimeException ignored){}
    }
    public static void enqueue(Context context){
        try{synchronized(SCHEDULE_LOCK){
            SharedPreferences p=prefs(context);
            if((!p.getBoolean("enabled",false)&&p.getString("consent","").isEmpty())||p.getBoolean("conflict",false))return;
            if(p.getString("consent","").isEmpty()&&p.contains("saved_generation")&&p.getString("generation","").equals(p.getString("saved_generation","-")))return;
            JobScheduler scheduler=context.getSystemService(JobScheduler.class);
            if(scheduler==null||scheduler.getPendingJob(JOB_ID)!=null)return;
            scheduler.schedule(new JobInfo.Builder(JOB_ID,new ComponentName(context,ReminderBackupJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true)
                .setBackoffCriteria(30000,JobInfo.BACKOFF_POLICY_EXPONENTIAL).build());
        }}catch(RuntimeException ignored){}
    }
    public static void cancel(Context context){
        try{
            JobScheduler scheduler=context.getSystemService(JobScheduler.class);
            if(scheduler!=null)scheduler.cancel(JOB_ID);
        }catch(RuntimeException ignored){}
    }
    @Override public boolean onStartJob(JobParameters params){
        Run run=new Run(params,prefs(this).getString("generation",""));current=run;
        new Thread(()->{
            boolean retry=true;
            AuthGateway auth=new AuthGateway(getApplicationContext());
            try(ReminderStore store=new ReminderStore(getApplicationContext())){
                ReminderBackup backup=new ReminderBackup(getApplicationContext(),auth,store);
                try{
                    retry=backup.sync(true,run.stopped::get,()->{},()->AlertEngine.reconcile(getApplicationContext(),store));
                }finally{backup.close();}
            }catch(Exception ignored){}finally{auth.close();}
            final boolean needsRetry=retry;
            new android.os.Handler(getMainLooper()).post(()->{
                if(current!=run||run.stopped.get())return;
                current=null;
                jobFinished(run.params,needsRetry);
                SharedPreferences p=prefs(this);
                if(!needsRetry&&!p.getBoolean("conflict",false)&&p.getBoolean("enabled",false)
                    &&!run.generation.equals(p.getString("generation",""))){
                    // A local write may have raced with completion of this job.
                    enqueue(this);
                }
            });
        },"PingMee backup job").start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters params){
        Run run=current;
        if(run!=null&&run.params.getJobId()==params.getJobId()){run.stopped.set(true);current=null;}
        SharedPreferences p=prefs(this);
        return !p.getBoolean("conflict",false)&&(p.getBoolean("enabled",false)||!p.getString("consent","").isEmpty());
    }
}
