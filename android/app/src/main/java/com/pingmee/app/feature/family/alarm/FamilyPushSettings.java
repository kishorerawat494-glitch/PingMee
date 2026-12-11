package com.pingmee.app.feature.family.alarm;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import com.pingmee.app.feature.auth.AuthGateway;
import java.util.UUID;

/** Explicit, account-bound consent. No Firebase dependency in the base source set. */
public final class FamilyPushSettings {
    /** All Firebase token mutations and account revocations share this lock (worker threads only). */
    public static final Object TOKEN_LIFECYCLE=new Object();
    private static final java.util.concurrent.atomic.AtomicLong requested=new java.util.concurrent.atomic.AtomicLong();
    public static long generation(){return requested.get();}
    private static final int JOB=0x504d4650;
    private static final String SERVICE="com.pingmee.app.feature.family.push.FamilyTokenJob";
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("family-push-consent-v1",Context.MODE_PRIVATE);}
    public record Consent(String owner,String id) {}
    public static boolean available(Context c){
        if(!AuthGateway.STAGED_CLOUD_ENABLED)return false;
        try{c.getPackageManager().getServiceInfo(new ComponentName(c.getPackageName(),SERVICE),0);return true;}
        catch(Exception e){return false;}
    }
    public static synchronized Consent consent(Context c,String owner){
        var p=prefs(c);String id=p.getString("registration","");
        return FamilyDeliveryPolicy.owned(owner,p.getString("owner",""))&&FamilyDeliveryPolicy.registration(id)?new Consent(owner,id):null;
    }
    public enum Status { UNAVAILABLE, OFF, REGISTERED, PENDING }
    public static synchronized Status registrationStatus(Context c,String owner){
        if(!available(c))return Status.UNAVAILABLE;
        if(consent(c,owner)==null)return Status.OFF;
        var p=prefs(c);
        return "registered".equals(p.getString("status","pending"))&&System.currentTimeMillis()-p.getLong("registeredAt",0)<6L*86400000L?Status.REGISTERED:Status.PENDING;
    }
    public static synchronized String status(Context c,String owner){
        return registrationStatus(c,owner).name().toLowerCase(java.util.Locale.ROOT);
    }
    private static SharedPreferences revocations(Context c){return c.getSharedPreferences("family-push-revocations-v1",Context.MODE_PRIVATE);}
    private static boolean rememberRevocation(Context c,String oldOwner,String id){
        return !(FamilyDeliveryPolicy.owned(oldOwner,oldOwner)&&FamilyDeliveryPolicy.registration(id))||
            revocations(c).edit().putString(id,oldOwner).commit();
    }
    public static synchronized boolean resetRequired(Context c){return prefs(c).getBoolean("resetToken",false);}
    public static synchronized boolean resetComplete(Context c,Consent expected){
        if(expected!=null&&!expected.equals(consent(c,expected.owner())))return false;
        if(expected==null&&!prefs(c).getString("owner","").isEmpty())return false;
        return prefs(c).edit().remove("resetToken").commit();
    }
    /** Never replay a revoke under a different account. Contains IDs only, not tokens. */
    public static void revokePending(Context c,AuthGateway auth) throws Exception{
        String owner=auth.familyOwner(),binding=auth.sessionBinding();
        boolean sessionReady=false;
        for(var item:revocations(c).getAll().entrySet()){
            if(!FamilyDeliveryPolicy.owned(owner,String.valueOf(item.getValue())))continue;
            if(!owner.equals(auth.familyOwner())||!binding.equals(auth.sessionBinding()))throw new java.io.IOException("account changed");
            // Before logout, try the shared guarded refresh if the old owner's session expired.
            if(!sessionReady){if(auth.familyBackgroundSession(owner,binding)==null)throw new java.io.IOException("session unavailable");sessionReady=true;}
            auth.familyDevice(owner,binding,item.getKey(),"",false);
            revocations(c).edit().remove(item.getKey()).commit();
        }
    }
    public static synchronized boolean enable(Context c,String owner){
        if(!available(c)||!FamilyDeliveryPolicy.owned(owner,owner))return false;
        if(consent(c,owner)==null){
            var p=prefs(c);
            rememberRevocation(c,p.getString("owner",""),p.getString("registration",""));
            // Even a legacy token with an unknown owner must be rotated before registration.
            if(!p.edit().clear().putBoolean("resetToken",true).putString("owner",owner)
                .putString("registration",UUID.randomUUID().toString()).putString("status","pending").commit())return false;
        }
        FamilyRefreshJob.ensurePeriodic(c);schedule(c);return true;
    }
    /** One bounded automatic rotation for a rejected registration, never for an unrelated revoke failure. */
    public static synchronized boolean requestRotation(Context c,Consent expected){
        if(expected==null||!expected.equals(consent(c,expected.owner()))||prefs(c).getBoolean("rotationAttempted",false))return false;
        return prefs(c).edit().putBoolean("rotationAttempted",true).putBoolean("resetToken",true).putString("status","pending").commit();
    }
    public static synchronized void mark(Context c,Consent expected,String status){
        if(expected!=null&&expected.equals(consent(c,expected.owner()))){
            var edit=prefs(c).edit().putString("status",status).putLong("registeredAt","registered".equals(status)?System.currentTimeMillis():0L);
            if("registered".equals(status))edit.remove("rotationAttempted");edit.apply();
        }
    }
    /** Check generation and update status under the same monitor as the rotation callback. */
    public static synchronized void markRegisteredIfCurrent(Context c,Consent expected,long version){
        if(version==requested.get())mark(c,expected,"registered");
    }
    /** A token rotation callback never stores raw tokens; mark the registration pending until the new token is acknowledged. */
    public static synchronized void tokenChanged(Context c,String owner){
        Consent current=consent(c,owner);if(current==null)return;
        mark(c,current,"pending");schedule(c);
    }
    public static synchronized void renewIfStale(Context c,String owner){
        if(consent(c,owner)!=null&&"pending".equals(status(c,owner)))schedule(c);
    }
    public static synchronized void schedule(Context c){requested.incrementAndGet();ensureScheduled(c);}
    public static synchronized void afterJob(Context c,long version,boolean retry){if(!retry&&version!=requested.get())ensureScheduled(c);}
    private static void ensureScheduled(Context c){
        if(!available(c))return;
        try{JobScheduler js=c.getSystemService(JobScheduler.class);if(js!=null&&js.getPendingJob(JOB)==null)js.schedule(new JobInfo.Builder(JOB,new ComponentName(c.getPackageName(),SERVICE))
            .setPersisted(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setBackoffCriteria(30000,JobInfo.BACKOFF_POLICY_EXPONENTIAL).build());}catch(RuntimeException ignored){}
    }
    public static synchronized boolean refresh(Context c,AuthGateway auth){
        if(!AuthGateway.STAGED_CLOUD_ENABLED){FamilyRefreshJob.cancelPeriodic(c);return true;}
        // A terminally revoked account retains an owner marker, but no usable session.
        String owner=auth.utilityOwner();var p=prefs(c);String cached=p.getString("owner","");
        if(!cached.isEmpty()&&!FamilyDeliveryPolicy.owned(owner,cached)){
            if(!rememberRevocation(c,cached,p.getString("registration","")))return false;
            if(!p.edit().clear().putBoolean("resetToken",true).commit())return false;
        }
        if(consent(c,owner)!=null)FamilyRefreshJob.ensurePeriodic(c);else FamilyRefreshJob.cancelPeriodic(c);
        if(consent(c,owner)!=null||resetRequired(c)||revocations(c).getAll().containsValue(owner))schedule(c);
        return true;
    }
    /** Persist opt-out and revocation before logout. Server retry stays account scoped. */
    public static void disable(Context c,AuthGateway auth){
        if(!AuthGateway.STAGED_CLOUD_ENABLED){FamilyRefreshJob.cancelPeriodic(c);return;}
        synchronized(TOKEN_LIFECYCLE){
            synchronized(FamilyPushSettings.class){
                var p=prefs(c);
                rememberRevocation(c,p.getString("owner",""),p.getString("registration",""));
                p.edit().clear().putBoolean("resetToken",true).commit();
            }
            FamilyRefreshJob.cancelPeriodic(c);
            try{revokePending(c,auth);}catch(Exception ignored){}finally{schedule(c);}
        }
    }
}
