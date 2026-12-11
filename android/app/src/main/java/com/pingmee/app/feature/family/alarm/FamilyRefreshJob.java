package com.pingmee.app.feature.family.alarm;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.family.data.FamilyGateway;

/** Network-constrained, coalesced family refresh; no FCM dependency in the base flavor. */
public final class FamilyRefreshJob extends JobService {
    private static final int JOB_ID=0x504d4641, PERIODIC_ID=0x504d4642;
    private static final Object SCHEDULE_LOCK=new Object();
    private static final java.util.concurrent.atomic.AtomicLong generation=new java.util.concurrent.atomic.AtomicLong();
    private static final class Run {
        final JobParameters params; final long version;
        volatile boolean stopped;
        Run(JobParameters p){params=p;version=generation.get();}
    }
    // JobService may receive separate one-shot and periodic runs; track by job ID.
    private final java.util.Map<Integer,Run> running=new java.util.HashMap<>();
    public static void ensurePeriodic(Context context){
        synchronized(SCHEDULE_LOCK){try{
            JobScheduler js=context.getSystemService(JobScheduler.class);
            if(js!=null&&js.getPendingJob(PERIODIC_ID)==null)js.schedule(new JobInfo.Builder(PERIODIC_ID,new ComponentName(context,FamilyRefreshJob.class))
                .setPersisted(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15*60_000L).build());
        }catch(RuntimeException ignored){}}
    }
    public static void cancelPeriodic(Context context){
        synchronized(SCHEDULE_LOCK){try{JobScheduler js=context.getSystemService(JobScheduler.class);if(js!=null)js.cancel(PERIODIC_ID);}catch(RuntimeException ignored){}}
    }
    public static void enqueue(Context context){
        synchronized(SCHEDULE_LOCK){
            generation.incrementAndGet();
            schedule(context);
        }
    }
    private static void schedule(Context context){
        try{
            JobScheduler js=context.getSystemService(JobScheduler.class);
            if(js==null||js.getPendingJob(JOB_ID)!=null)return;
            js.schedule(new JobInfo.Builder(JOB_ID,new ComponentName(context,FamilyRefreshJob.class))
                .setPersisted(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setBackoffCriteria(30000,JobInfo.BACKOFF_POLICY_EXPONENTIAL).build());
        }catch(RuntimeException ignored){}
    }
    public static void cancel(Context context){
        synchronized(SCHEDULE_LOCK){
            generation.incrementAndGet();
            JobScheduler js=context.getSystemService(JobScheduler.class);
            if(js!=null){js.cancel(JOB_ID);js.cancel(PERIODIC_ID);}
        }
    }
    @Override public boolean onStartJob(JobParameters params){
        if(!AuthGateway.STAGED_CLOUD_ENABLED)return false;
        Run run=new Run(params);int id=params.getJobId();Run previous=running.put(id,run);if(previous!=null)previous.stopped=true;
        new Thread(()->{
            boolean retry=false;
            AuthGateway auth=new AuthGateway(getApplicationContext());
            try{
                // WS03 serializes credential rotation across foreground and background instances.
                final String owner=auth.familyOwner(),binding=auth.sessionBinding();
                if((id!=PERIODIC_ID||FamilyPushSettings.consent(this,auth.familyOwner())!=null)&&!run.stopped&&auth.familyBackgroundSession(owner,binding)!=null&&!run.stopped){
                    if(id==PERIODIC_ID)FamilyPushSettings.renewIfStale(this,auth.familyOwner());
                    FamilyAlarmReceiver.reconcile(getApplicationContext(),new FamilyGateway(auth,false,owner,binding),()->run.stopped||run.version!=generation.get()||!binding.equals(auth.sessionBinding())||(id==PERIODIC_ID&&FamilyPushSettings.consent(this,auth.familyOwner())==null));
                }
            }catch(Exception ignored){retry=!run.stopped&&run.version==generation.get()&&!auth.familyOwner().isEmpty()&&(id!=PERIODIC_ID||FamilyPushSettings.consent(this,auth.familyOwner())!=null);}
            finally{auth.close();}
            final boolean again=retry;
            new Handler(getMainLooper()).post(()->{
                if(running.get(id)!=run||run.stopped)return;
                running.remove(id);jobFinished(params,id==JOB_ID&&again);
                synchronized(SCHEDULE_LOCK){if(id==JOB_ID&&!again&&generation.get()!=run.version)schedule(this);}
                if(id==PERIODIC_ID&&again)enqueue(this);
            });
        },"PingMee family refresh").start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters params){
        Run run=running.get(params.getJobId());if(run!=null&&run.params==params){run.stopped=true;running.remove(params.getJobId());}
        return params.getJobId()==JOB_ID;
    }
}
