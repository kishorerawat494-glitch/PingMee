package com.pingmee.app.feature.reminder.backup;
import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.reminder.alarm.AlertEngine;
import com.pingmee.app.feature.reminder.data.ReminderStore;
import android.app.job.*;
import android.content.*;
import android.net.*;
import android.os.*;
import java.util.HashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Reuses existing registered JobService; periodic catch-up plus immediate durable retry. */
public final class ReminderBackupJob extends JobService {
    private static final int JOB_ID=0x504d5359, PERIODIC_ID=0x504d535a;
    private static final Object SCHEDULE_LOCK=new Object();
    private final HashMap<Integer,Run> runs=new HashMap<>();
    private static final class Run {final JobParameters params;final AtomicBoolean stopped=new AtomicBoolean();Run(JobParameters p){params=p;}}
    public static boolean online(Context c){try{ConnectivityManager m=c.getSystemService(ConnectivityManager.class);Network n=m==null?null:m.getActiveNetwork();NetworkCapabilities caps=n==null?null:m.getNetworkCapabilities(n);return caps!=null&&caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);}catch(RuntimeException ex){return false;}}
    private static boolean requested(Context c){AuthGateway a=new AuthGateway(c.getApplicationContext());try{return ReminderBackup.enabled(c,a.backupOwner());}finally{a.close();}}
    public static void enqueueChange(Context c){enqueue(c);}
    public static void enqueue(Context c){schedule(c,JOB_ID,false);}
    public static void ensurePeriodic(Context c){schedule(c,PERIODIC_ID,true);}
    private static void schedule(Context c,int id,boolean periodic){
        try{synchronized(SCHEDULE_LOCK){
            if(!requested(c))return;
            JobScheduler scheduler=c.getSystemService(JobScheduler.class);if(scheduler==null||scheduler.getPendingJob(id)!=null)return;
            JobInfo.Builder b=new JobInfo.Builder(id,new ComponentName(c,ReminderBackupJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true);
            if(periodic)b.setPeriodic(15*60*1000L);else b.setBackoffCriteria(30000,JobInfo.BACKOFF_POLICY_EXPONENTIAL);
            scheduler.schedule(b.build());
        }}catch(RuntimeException ignored){}
    }
    public static void cancel(Context c){try{synchronized(SCHEDULE_LOCK){JobScheduler s=c.getSystemService(JobScheduler.class);if(s!=null){s.cancel(JOB_ID);s.cancel(PERIODIC_ID);}}}catch(RuntimeException ignored){}}
    @Override public boolean onStartJob(JobParameters params){
        if(!requested(this))return false;
        Run run=new Run(params);Run previous=runs.put(params.getJobId(),run);if(previous!=null)previous.stopped.set(true);
        new Thread(()->{
            boolean retry=true;AuthGateway auth=new AuthGateway(getApplicationContext());
            try(ReminderStore db=new ReminderStore(getApplicationContext())){
                ReminderBackup backup=new ReminderBackup(getApplicationContext(),auth,db);
                try{retry=backup.sync(true,run.stopped::get,()->{},()->AlertEngine.reconcile(getApplicationContext(),db));}finally{backup.close();}
            }catch(Exception ignored){}finally{auth.close();}
            final boolean again=retry;
            new Handler(getMainLooper()).post(()->{
                if(runs.get(params.getJobId())!=run||run.stopped.get())return;
                runs.remove(params.getJobId());boolean active=requested(this);
                jobFinished(params,again&&active&&params.getJobId()==JOB_ID);
                if(active&&params.getJobId()==PERIODIC_ID&&again)enqueue(this);
            });
        },"PingMee personal sync").start();return true;
    }
    @Override public boolean onStopJob(JobParameters params){Run run=runs.get(params.getJobId());if(run!=null){runs.remove(params.getJobId());run.stopped.set(true);}return params.getJobId()==JOB_ID&&requested(this);}
    @Override public void onDestroy(){for(Run r:runs.values())r.stopped.set(true);runs.clear();super.onDestroy();}
}
