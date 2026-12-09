package com.pingmee.app.feature.family.push;

import android.app.job.JobParameters;
import android.app.job.JobService;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.messaging.FirebaseMessaging;
import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.family.alarm.FamilyPushSettings;
import java.util.concurrent.TimeUnit;

/** Only included in Firebase-enabled builds; registration is never automatic for guests. */
public final class FamilyTokenJob extends JobService {
    private volatile JobParameters running;
    @Override public boolean onStartJob(JobParameters p){
        if(!AuthGateway.STAGED_CLOUD_ENABLED)return false;
        running=p;
        final long version=FamilyPushSettings.generation();
        new Thread(()->{
            boolean retry=false;
            AuthGateway auth=new AuthGateway(getApplicationContext());
            FamilyPushSettings.Consent consent=null;
            try{
                synchronized(FamilyPushSettings.TOKEN_LIFECYCLE){
                    if(running!=p)return;
                    final String owner=auth.familyOwner(),binding=auth.sessionBinding();
                    consent=FamilyPushSettings.consent(this,owner);
                    FirebaseMessaging f=FirebaseMessaging.getInstance();
                    f.setAutoInitEnabled(false);
                    // A reset must complete before a different account can acquire a token.
                    if(FamilyPushSettings.resetRequired(this)){
                        Tasks.await(f.deleteToken(),12,TimeUnit.SECONDS);
                        if(!FamilyPushSettings.resetComplete(this,consent))throw new java.io.IOException("consent changed");
                    }
                    if((consent!=null||!owner.isEmpty())&&running==p&&auth.familyBackgroundSession(owner,binding)!=null)FamilyPushSettings.revokePending(this,auth);
                    if(consent!=null&&running==p&&binding.equals(auth.sessionBinding())&&auth.familySession(false)!=null){
                        String token=Tasks.await(f.getToken(),12,TimeUnit.SECONDS);
                        if(running==p&&binding.equals(auth.sessionBinding())&&consent.equals(FamilyPushSettings.consent(this,auth.familyOwner()))){
                            try{auth.familyDevice(consent.owner(),binding,consent.id(),token,true);}
                            catch(AuthGateway.Rejected rejection){
                                if((rejection.code==400||rejection.code==409||rejection.code==422)&&running==p
                                    &&binding.equals(auth.sessionBinding())&&consent.equals(FamilyPushSettings.consent(this,auth.familyOwner()))&&FamilyPushSettings.requestRotation(this,consent))
                                    throw new java.io.IOException("token rotation pending",rejection);
                                throw rejection;
                            }
                            if(binding.equals(auth.sessionBinding())&&consent.equals(FamilyPushSettings.consent(this,auth.familyOwner()))){
                                FamilyPushSettings.markRegisteredIfCurrent(this,consent,version);
                            }
                            else if(binding.equals(auth.sessionBinding()))try{auth.familyDevice(consent.owner(),binding,consent.id(),"",false);}catch(Exception ignored){}
                        }
                    }
                }
            }catch(AuthGateway.Rejected e){FamilyPushSettings.mark(this,consent,"pending");retry=running==p&&(e.code==429||e.code>=500);}
            catch(Exception e){FamilyPushSettings.mark(this,consent,"pending");retry=running==p;}
            finally{auth.close();}
            final boolean again=retry;
            new android.os.Handler(getMainLooper()).post(()->{if(running==p){running=null;jobFinished(p,again);FamilyPushSettings.afterJob(this,version,again);}});
        },"PingMee FCM registration").start();return true;
    }
    @Override public boolean onStopJob(JobParameters p){if(running==p)running=null;return true;}
}
