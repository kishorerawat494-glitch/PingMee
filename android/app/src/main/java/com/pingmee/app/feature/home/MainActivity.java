package com.pingmee.app.feature.home;


import com.pingmee.app.feature.profile.ProfilePhoto;
import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.auth.AuthPolicy;
import com.pingmee.app.feature.family.alarm.FamilyAlarmReceiver;
import com.pingmee.app.feature.family.alarm.FamilyRefreshJob;
import com.pingmee.app.feature.family.alarm.FamilyPushSettings;
import com.pingmee.app.feature.family.data.FamilyGateway;
import com.pingmee.app.feature.reminder.alarm.AlarmMode;
import com.pingmee.app.feature.reminder.alarm.AlarmVoice;
import com.pingmee.app.feature.reminder.alarm.AlertDiagnostics;
import com.pingmee.app.feature.reminder.alarm.AlertEngine;
import com.pingmee.app.feature.reminder.alarm.DueReminderScreen;
import com.pingmee.app.feature.reminder.backup.ReminderBackup;
import com.pingmee.app.feature.reminder.backup.TaskRealtime;
import com.pingmee.app.feature.reminder.data.MarketDefaults;
import com.pingmee.app.feature.reminder.data.NativeCopy;
import com.pingmee.app.feature.reminder.data.PlanRules;
import com.pingmee.app.feature.reminder.data.ReminderStore;
import com.pingmee.app.feature.reminder.data.PersonalAlarmMetadata;
import com.pingmee.app.feature.reminder.data.SmartPlanner;
import com.pingmee.app.feature.reminder.data.TaskIconSync;
import com.pingmee.app.feature.voice.GeminiReminderTurn;
import com.pingmee.app.feature.voice.GeminiSession;
import com.pingmee.app.feature.voice.LiveVoice;
import com.pingmee.app.feature.voice.SoftSpeech;
import com.pingmee.app.feature.voice.SpeechLocaleRules;
import com.pingmee.app.feature.voice.VoiceDraft;
import com.pingmee.app.feature.voice.VoiceRecoveryRules;
import com.pingmee.app.feature.voice.VoiceBatchRules;
import com.pingmee.app.feature.reminder.model.ReminderOrder;
import com.pingmee.app.feature.voice.VoicePreferenceRules;
import com.pingmee.app.ui.UiFeedback;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.InputFilter;
import android.view.ViewGroup;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.time.*;
import java.util.*;

public final class MainActivity extends Activity {
    private static final String ORIGIN="https://remindai.invalid/";
    private static final int INK=0xff182822, MUTED=0xff52645c;
    private ReminderStore db;
    private ReminderBackup backup;
    private TaskRealtime taskRealtime;
    private boolean taskRealtimeStarted;
    private final android.os.Handler backupHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable backupTick=new Runnable(){public void run(){
        if(!foreground||closed)return;
        refreshPersonalSync();
        updateTaskRealtime();
        if(taskRealtime!=null&&taskRealtimeStarted)taskRealtime.tick();
        if(auth!=null)auth.retryUtilityV2();
        js("window.flushUtilityCloudPending?.()");
        backupHandler.postDelayed(this,45000);
    }};
    private void updateTaskRealtime(){
        if(taskRealtime==null)return;
        boolean enabled=foreground&&!closed&&backup!=null&&backup.enabled();
        if(enabled==taskRealtimeStarted)return;
        taskRealtimeStarted=enabled;
        if(enabled)taskRealtime.start();else taskRealtime.stop();
    }
    private void refreshPersonalSync(){
        if(!closed&&backup!=null)backup.refresh(()->runOnUiThread(()->{if(!closed){updateTaskRealtime();render();}}),
            ()->runOnUiThread(()->{if(!closed){AlertEngine.reconcile(this,db);render();}}));
    }
    private AlertDialog legacyNoticeDialog;
    private boolean showLegacyReminderNotice(){
        if(closed||!foreground||db==null||db.legacyQuarantineCount()==0||getPreferences(0).getBoolean("legacy-reminders-notice-shown",false))return false;
        if(legacyNoticeDialog!=null&&legacyNoticeDialog.isShowing())return true;
        legacyNoticeDialog=new AlertDialog.Builder(this).setTitle("Earlier device reminders")
            .setMessage("Earlier reminders remain on this phone. Their ownership could not be verified, so their alerts are paused until safe recovery is available. No records were deleted or assigned to this account.")
            .setPositiveButton("OK",(d,w)->getPreferences(0).edit().putBoolean("legacy-reminders-notice-shown",true).commit()).setCancelable(false).show();
        return true;
    }
    private AlertDialog personalConflictDialog;
    private android.content.SharedPreferences accountEnvelopePrefs;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener accountEnvelopeListener=(prefs,key)->{
        if(!"account".equals(key)&&!"profile-binding".equals(key))return;
        runOnUiThread(this::onAccountEnvelopeChanged);
    };
    private void onAccountEnvelopeChanged(){
        if(closed)return;
        invalidateVoiceContextIfChanged();
        closeDueReminder();
        closePersonalConflict();
        if(db!=null)AlertEngine.reconcile(this,db);
        render();
    }
    private void showPersonalArchive(String owner,String binding){
        if(closed||!foreground||!auth.localActionCurrent(owner,binding))return;
        java.util.function.BooleanSupplier current=()->!closed&&foreground&&auth.localActionCurrent(owner,binding);
        try(ReminderStore bound=new ReminderStore(this,owner,binding)){
            var entries=com.pingmee.app.feature.reminder.data.PersonalReminderConflict.archived(bound,owner,current);
            if(entries.isEmpty()){Toast.makeText(this,"No recoverable archived conflicts",Toast.LENGTH_SHORT).show();return;}
            String[] names=entries.stream().map(e->e.title()+" · "+date(e.resolvedAt())).toArray(String[]::new);
            closePersonalConflict();personalConflictDialog=new AlertDialog.Builder(this).setTitle("Archived reminder conflicts").setItems(names,(dlg,index)->{
                if(!current.getAsBoolean())return;
                var entry=entries.get(index);
                personalConflictDialog=new AlertDialog.Builder(this).setTitle("Recover as a new reminder?")
                  .setMessage(entry.title()+"\nThe original conflict archive stays intact. Past occurrences remain missed until you edit their time.")
                  .setNegativeButton("Cancel",null).setPositiveButton("Recover copy",(d,w)->{
                     if(!current.getAsBoolean())return;
                     try(ReminderStore target=new ReminderStore(this,owner,binding)){
                       if(com.pingmee.app.feature.reminder.data.PersonalReminderConflict.recoverArchiveAsCopy(target,owner,entry,current)&&current.getAsBoolean()){
                         AlertEngine.reconcile(this,target);refreshPersonalSync();render();
                       }
                     }catch(RuntimeException ex){Toast.makeText(this,"Recovery not saved",Toast.LENGTH_SHORT).show();}
                  }).show();
            }).setNegativeButton("Close",null).show();
        }catch(RuntimeException ex){Toast.makeText(this,"Archive unavailable",Toast.LENGTH_SHORT).show();}
    }
    private boolean personalConflictBusy;
    private void closePersonalConflict(){if(personalConflictDialog!=null){personalConflictDialog.dismiss();personalConflictDialog=null;}}
    private void showPersonalConflicts(String owner){
        if(closed||!foreground||personalConflictBusy||!owner.equals(auth.backupOwner()))return;
        final String stamp=auth.personalSyncStampV4();
        final java.util.function.BooleanSupplier current=()->!closed&&owner.equals(auth.backupOwner())&&stamp.equals(auth.personalSyncStampV4())&&!stamp.isEmpty();
        personalConflictBusy=true;
        try{authWorker.execute(()->{
            com.pingmee.app.feature.reminder.data.PersonalReminderConflict.Review review=null;
            try(ReminderStore local=new ReminderStore(this)){
                var session=auth.personalSyncSessionV4();
                if(session!=null&&current.getAsBoolean()){
                    var entries=com.pingmee.app.feature.reminder.data.PersonalReminderConflict.list(local,owner,current);
                    if(!entries.isEmpty())review=com.pingmee.app.feature.reminder.data.PersonalReminderConflict.review(local,owner,entries.get(0),current,after->auth.readPersonalTaskSnapshotV4(session,after));
                }
            }catch(Exception ignored){}
            final var shown=review;
            runOnUiThread(()->{
                personalConflictBusy=false;if(closed||!foreground||!current.getAsBoolean())return;
                if(shown==null){Toast.makeText(this,"Cloud version unavailable. Local changes are preserved.",Toast.LENGTH_LONG).show();return;}
                closePersonalConflict();
                String cloud=shown.remote().optBoolean("deleted")?"Deleted in cloud":shown.remote().optString("title")+" — "+new java.util.Date(shown.remote().optLong("due"));
                personalConflictDialog=new AlertDialog.Builder(this).setTitle("Review reminder conflict")
                    .setMessage("Local: "+shown.entry().localTitle()+" ("+shown.entry().operation()+")\nCloud: "+cloud+"\nLocal changes are archived in either case.")
                    .setNegativeButton("Cancel",null)
                    .setNeutralButton("Use Cloud",(d,w)->resolvePersonalConflict(owner,stamp,shown,com.pingmee.app.feature.reminder.data.PersonalReminderConflict.Choice.USE_CLOUD))
                    .setPositiveButton("Keep Local as Copy",(d,w)->resolvePersonalConflict(owner,stamp,shown,com.pingmee.app.feature.reminder.data.PersonalReminderConflict.Choice.KEEP_LOCAL_AS_COPY)).show();
            });
        });}catch(java.util.concurrent.RejectedExecutionException e){personalConflictBusy=false;}
    }
    private void resolvePersonalConflict(String owner,String stamp,com.pingmee.app.feature.reminder.data.PersonalReminderConflict.Review shown,com.pingmee.app.feature.reminder.data.PersonalReminderConflict.Choice choice){
        if(closed||!foreground||personalConflictBusy||!owner.equals(auth.backupOwner())||!stamp.equals(auth.personalSyncStampV4()))return;
        personalConflictBusy=true;
        try{authWorker.execute(()->{
            boolean resolved=false;
            final java.util.function.BooleanSupplier current=()->!closed&&owner.equals(auth.backupOwner())&&stamp.equals(auth.personalSyncStampV4());
            try(ReminderStore local=new ReminderStore(this)){
                var session=auth.personalSyncSessionV4();
                if(session!=null&&current.getAsBoolean())resolved=com.pingmee.app.feature.reminder.data.PersonalReminderConflict.resolve(local,owner,shown,choice,current,after->auth.readPersonalTaskSnapshotV4(session,after)).resolved();
            }catch(Exception ignored){}
            final boolean success=resolved;
            runOnUiThread(()->{personalConflictBusy=false;if(closed||!foreground||!current.getAsBoolean())return;
                Toast.makeText(this,success?"Reminder conflict resolved.":"Reminder changed or cloud unavailable. Nothing discarded.",Toast.LENGTH_LONG).show();
                if(success){AlertEngine.reconcile(this,db);render();refreshPersonalSync();}
            });
        });}catch(java.util.concurrent.RejectedExecutionException e){personalConflictBusy=false;}
    }
    private WebView web;
    private UiFeedback uiFeedback;
    private boolean feedbackSound(){
        try{return new JSONObject(getPreferences(0).getString("ui_settings","{}")).optBoolean("soundEffects",false);}
        catch(org.json.JSONException ignored){return false;}
    }
    private void confirmedFeedback(boolean assistant){
        runOnUiThread(()->{
            if(closed||!foreground||uiFeedback==null||web==null)return;
            boolean spokenReply=false;
            try{spokenReply=assistant&&new JSONObject(getPreferences(0).getString("ui_settings","{}")).optBoolean("voice",true);}
            catch(org.json.JSONException ignored){}
            uiFeedback.confirm(web,feedbackSound()&&recognizer==null&&!spokenReply&&(tts==null||!tts.isSpeaking()));
        });
    }

    private android.speech.tts.TextToSpeech tts;
    private boolean speakReady;
    private volatile boolean closed;
    private android.speech.SpeechRecognizer recognizer;
    private int replyTurn;
    private final android.os.Handler replyHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private void replyDone(int id,boolean resume){
        if(id<=0||replyTurn!=id)return;
        replyTurn=0;
        js("window.nativeVoiceTurnEnded?.("+id+","+(resume&&foreground)+")");
    }
    private Locale pendingVoice;
    private boolean pendingVoiceAuto,pendingVoiceSession,voicePermissionReady;
    private AuthGateway auth;
    private TaskIconSync taskIconSync;

    private volatile boolean authBusy;
    private boolean loginIntentRestored;
    private final java.util.concurrent.ExecutorService authWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.atomic.AtomicBoolean utilityPullRunning=new java.util.concurrent.atomic.AtomicBoolean();
    private String marketRegion="",marketLanguage="en";
    private boolean marketNeedsChoice;
    private int weekStartsOn=1;
    private void initMarket(){
        android.content.SharedPreferences prefs=getSharedPreferences("market_defaults",MODE_PRIVATE);
        Locale device=getResources().getConfiguration().getLocales().get(0);
        String network="";
        try{
            android.telephony.TelephonyManager telephony=getSystemService(android.telephony.TelephonyManager.class);
            if(telephony!=null)network=telephony.getNetworkCountryIso();
        }catch(RuntimeException ignored){}
        marketRegion=MarketDefaults.region(network,device.getCountry());
        if(marketRegion.isEmpty())marketRegion=prefs.getString("region","");
        marketLanguage=MarketDefaults.autoLanguage(device.toLanguageTag(),marketRegion);
        marketNeedsChoice=MarketDefaults.needsChoice(device.toLanguageTag(),marketRegion);
        if(!marketRegion.equals(prefs.getString("region","")))prefs.edit().putString("region",marketRegion).apply();
        // Android locale (including its first-weekday override), not permission-based location.
        weekStartsOn=java.time.temporal.WeekFields.of(device).getFirstDayOfWeek().getValue()%7;
    }
    private void refreshCloudProfile(){
        if(auth!=null)auth.syncProfile(()->runOnUiThread(()->{if(!closed)render();}));
    }
    private void authMessage(String event){
        final String binding=auth==null?"":auth.sessionBinding();
        if("Signed in.".equals(event)&&(auth==null||!auth.status().optBoolean("signedIn")))return;
        if("Signed in.".equals(event)){FamilyAlarmReceiver.pruneOtherOwners(this);refreshFamilyAlarms();FamilyPushSettings.refresh(this,auth);refreshCloudProfile();refreshPersonalSync();}
        final boolean accountTransition="Signed in.".equals(event)||("Signed out.".equals(event)||event.startsWith("Signed out on this device."))||"Account deleted.".equals(event);
        runOnUiThread(()->{
            if(closed||auth==null)return;
            if(!binding.equals(auth.sessionBinding())){invalidateVoiceContextIfChanged();return;}
            invalidateVoiceContextIfChanged(accountTransition);
            if(accountTransition){if(taskRealtime!=null){taskRealtime.stop();taskRealtimeStarted=false;updateTaskRealtime();}swipeUndo.clear();closeDueReminder();com.pingmee.app.feature.widget.WidgetLifecycle.invalidate(this);}
            if(db!=null&&("Signed in.".equals(event)||("Signed out.".equals(event)||event.startsWith("Signed out on this device."))||"Account deleted.".equals(event))){
                closePersonalConflict();closeDueReminder();
                com.pingmee.app.feature.reminder.backup.ReminderBackupJob.cancel(this);
                AlertEngine.reconcile(this,db);render();refreshPersonalSync();
            }
            js("window.pingmeeUtilityOwnerChangedV2?.();window.familyOwnerChanged?.();window.voiceOwnerChanged?.("+accountTransition+");window.accountResult?.("+JSONObject.quote(event)+")");
        });
    }
    private void handleLoginIntent(Intent intent){
        if(auth==null||intent==null||!auth.accepts(intent)||closed)return;
        // Queue callbacks even when a refresh is underway; gateway clears the pending request only on successful exchange.
        try{authWorker.execute(()->{
            try{
                String state=auth.finish(intent);
                if("recovery".equals(state))runOnUiThread(this::showPasswordRecovery);
                else authMessage("Signed in.");
            }catch(Exception e){if(!auth.status().optBoolean("signedIn")&&!auth.recoveryReady())authMessage("Sign-in or recovery link invalid or expired. Start again.");}
        });}catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    private android.app.AlertDialog recoveryDialog;
    private void showPasswordRecovery(){
        if(closed||isFinishing()||isDestroyed()||!auth.recoveryReady()||(recoveryDialog!=null&&recoveryDialog.isShowing()))return;
        final String recoveryBinding=auth.recoveryBinding();if(recoveryBinding.isEmpty())return;
        android.widget.LinearLayout fields=new android.widget.LinearLayout(this);fields.setOrientation(android.widget.LinearLayout.VERTICAL);fields.setPadding(32,8,32,8);
        android.widget.EditText password=new android.widget.EditText(this), confirm=new android.widget.EditText(this);
        for(android.widget.EditText field:new android.widget.EditText[]{password,confirm}){field.setInputType(129);field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(128)});fields.addView(field);}
        password.setHint("New password (at least 8 characters)");confirm.setHint("Confirm new password");
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setTitle("Reset password").setView(fields)
            .setNegativeButton("Cancel",(d,w)->auth.cancelRecovery(recoveryBinding)).setPositiveButton("Reset",null).create();
        recoveryDialog=dialog;dialog.setOnCancelListener(d->auth.cancelRecovery(recoveryBinding));
        dialog.setOnDismissListener(d->{password.setText("");confirm.setText("");if(recoveryDialog==dialog)recoveryDialog=null;});
        dialog.show();dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        dialog.getButton(-1).setOnClickListener(v->{
            String value=password.getText().toString();
            if(value.length()<8||!value.equals(confirm.getText().toString())){confirm.setError("Enter matching passwords of at least 8 characters.");return;}
            if(authBusy)return;authBusy=true;dialog.getButton(-1).setEnabled(false);dialog.getButton(-2).setEnabled(false);dialog.setCancelable(false);
            password.setText("");confirm.setText("");
            try{authWorker.execute(()->{
                boolean success=false,revoked=false;try{revoked=auth.resetPassword(value,recoveryBinding);success=true;}catch(Exception ignored){}finally{authBusy=false;}
                final boolean done=success,serverRevoked=revoked;runOnUiThread(()->{if(closed||!dialog.isShowing())return;
                    if(done){dialog.dismiss();authMessage(serverRevoked?"Password reset. Sign in with your new password.":"Password reset. Sign in again; other session revocation was not confirmed.");}
                    else{dialog.getButton(-1).setEnabled(true);dialog.getButton(-2).setEnabled(true);dialog.setCancelable(true);password.setError("Reset failed. Try again or request a fresh link.");}
                });
            });}catch(java.util.concurrent.RejectedExecutionException e){authBusy=false;dialog.dismiss();}
        });
    }
    private final java.util.concurrent.atomic.AtomicReference<Uri> familyTarget=new java.util.concurrent.atomic.AtomicReference<>();
    private void takeFamilyIntent(Intent intent){
        if(intent!=null&&FamilyAlarmReceiver.OPEN.equals(intent.getAction())&&!FamilyAlarmReceiver.openTarget(this,intent.getData()).isEmpty())familyTarget.set(intent.getData());
    }
    private final java.util.concurrent.atomic.AtomicLong alertTarget=new java.util.concurrent.atomic.AtomicLong();
    private void takeAlertIntent(Intent intent){
        if(intent==null||!AlertEngine.OPEN.equals(intent.getAction()))return;
        Uri uri=intent.getData();
        if(uri==null||!"remindai".equals(uri.getScheme())||!"reminder".equals(uri.getEncodedAuthority())
                ||uri.getEncodedQuery()!=null||uri.getEncodedFragment()!=null)return;
        String path=uri.getEncodedPath();
        if(path==null||!path.matches("/[1-9][0-9]{0,18}"))return;
        try {
            long id=Long.parseLong(path.substring(1));
            if(db.get(id)!=null)alertTarget.set(id);
        }catch(NumberFormatException ignored){}
    }
    private String ws08WidgetTarget="", ws08WidgetToken="", ws08WidgetOwner="";
    private boolean ws08WebReady=false;
    private void ws08TakeWidgetIntent(Intent intent){
        if(intent==null||!"com.pingmee.app.WIDGET_NAV".equals(intent.getAction()))return;
        String target=intent.getStringExtra("ws08_screen"), token=intent.getStringExtra("ws08_token");
        String owner=auth==null?"":auth.utilityOwner();
        if(com.pingmee.app.feature.widget.ProductivityWidget.authorizeNavigation(this,owner,target,token)){
            ws08WidgetTarget=target;ws08WidgetToken=token;ws08WidgetOwner=owner;
        }else{ws08WidgetTarget="";ws08WidgetToken="";ws08WidgetOwner="";}
        intent.setAction(null);intent.setData(null);intent.removeExtra("ws08_screen");intent.removeExtra("ws08_token");
        ws08DispatchWidget();
    }
    private void ws08DispatchWidget(){
        if(!ws08WebReady||ws08WidgetTarget.isEmpty()||auth==null)return;
        String target=ws08WidgetTarget, token=ws08WidgetToken, owner=ws08WidgetOwner;
        ws08WidgetTarget="";ws08WidgetToken="";ws08WidgetOwner="";
        if(owner.equals(auth.utilityOwner())&&com.pingmee.app.feature.widget.ProductivityWidget.authorizeNavigation(this,owner,target,token))
            js("window.ws08WidgetNavigate?.("+JSONObject.quote(target)+","+JSONObject.quote(owner)+")");
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        ws08TakeWidgetIntent(intent);
        takeAlertIntent(intent);
        takeFamilyIntent(intent);
        handleLoginIntent(intent);
        render();js("window.familyOpenFromNative?.()");
    }
    private android.window.OnBackInvokedCallback backCallback;
    private LiveVoice liveVoice;
    private volatile boolean foreground;
    private final java.util.concurrent.atomic.AtomicBoolean reminderOnlineBusy=new java.util.concurrent.atomic.AtomicBoolean();
    private boolean onlineReminderAllowed(){
        try{return GeminiSession.enabled(auth)&&new JSONObject(getPreferences(0).getString("ui_settings","{}")).optBoolean("onlineReminderHelp",false);}
        catch(Exception ignored){return false;}
    }
    private void onlineReminder(int id,String text){
        if(id<=0||closed||!foreground||!onlineReminderAllowed()||text==null||text.isBlank()||text.length()>8000||!reminderOnlineBusy.compareAndSet(false,true)){
            js("window.onlineReminderResult?.("+id+",null)");return;
        }
        final String voiceOwner=auth.familyOwner();
        final long requestEpoch=voiceContextEpoch.get();
        final String requestBinding=voiceBinding();
        if(voiceOwner.isEmpty()){reminderOnlineBusy.set(false);js("window.onlineReminderResult?.("+id+",null)");return;}
        Thread worker=new Thread(()->{
            JSONObject result=null;
            try{result=GeminiReminderTurn.run(auth,text,voiceOwner,()->!closed&&foreground&&requestEpoch==voiceContextEpoch.get()&&voiceBindingCurrent(requestBinding)&&onlineReminderAllowed());}catch(Exception ignored){}
            finally{reminderOnlineBusy.set(false);}
            String value=result==null||!onlineReminderAllowed()?"null":result.toString();
            runOnUiThread(()->{if(!closed&&foreground&&requestEpoch==voiceContextEpoch.get()&&voiceBindingCurrent(requestBinding)&&voiceOwner.equals(auth.familyOwner()))js("window.onlineReminderResult?.("+id+","+(onlineReminderAllowed()?value:"null")+")");});
        },"PingMee online reminder");worker.start();
    }
    private final java.util.concurrent.atomic.AtomicLong voiceContextEpoch=new java.util.concurrent.atomic.AtomicLong();
    private int liveTag;
    private boolean liveRetryPending;
    private String activeLiveKind="";
    private final android.os.Handler liveRetryHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private String[] pendingLive;
    private void endLive(){
        pendingLive=null;activeLiveKind="";liveTag++;liveRetryPending=false;liveRetryHandler.removeCallbacksAndMessages(null);
        if(liveVoice!=null){liveVoice.stop();liveVoice=null;}
    }
    private void startLive(String kind,String target) {
        if(!foreground||closed||liveVoice!=null||liveRetryPending)return;
        if(!GeminiSession.enabled(auth)){liveMessage("error","","Live voice is not available.");return;}
        if(!"talk".equals(kind)&&!"interpret".equals(kind)&&!"reminder".equals(kind))return;
        if("reminder".equals(kind)&&!liveReminderAudioAllowed()){liveMessage("error","","Online reminder audio is off. Device voice is available.");return;}
        if("interpret".equals(kind)&&(!GeminiSession.targetSupported(target)))return;
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            pendingLive=new String[]{kind,target};
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},45);return;
        }
        clearVoiceSession();pendingVoice=null;voicePermissionReady=false;stopVoice();replyDone(replyTurn,false);if(tts!=null)tts.stop();
        final String voiceOwner=auth.familyOwner();
        if(voiceOwner.isEmpty()){liveMessage("error","","Sign in to use Live voice.");return;}
        int tag=++liveTag;
        connectLive(kind,target,voiceOwner,voiceBinding(),tag,0);
    }
    private boolean liveReminderAudioAllowed(){
        try{return new JSONObject(getPreferences(0).getString("ui_settings","{}")).optBoolean("liveReminderAudio",false);}catch(Exception ignored){return false;}
    }
    private void connectLive(String kind,String target,String voiceOwner,String binding,int tag,int retries){
        if(!voiceBindingCurrent(binding)){endLive();return;}
        if("reminder".equals(kind)&&!liveReminderAudioAllowed()){liveMessage("error","","Online reminder audio is off.");return;}
        String style="Auto";double rate=0.95;
        try{JSONObject prefs=new JSONObject(getPreferences(0).getString("ui_settings","{}"));style=VoicePreferenceRules.style(prefs.optString("style"));rate=prefs.optDouble("rate",0.95);}catch(Exception ignored){}
        activeLiveKind=kind;
        liveVoice=new LiveVoice(auth,kind,target,retries,voiceOwner,style,rate,()->!closed&&foreground&&voiceBindingCurrent(binding)&&(!"reminder".equals(kind)||liveReminderAudioAllowed()),(state,role,value)->runOnUiThread(()->{
            if(tag!=liveTag)return;
            if(!foreground||!voiceBindingCurrent(binding)||!voiceOwner.equals(auth.familyOwner())){endLive();return;}
            if("retry".equals(state)){
                liveVoice=null;liveRetryPending=true;liveMessage("reconnecting","","Reconnecting with a new session. Previous audio will not be replayed.");
                liveRetryHandler.postDelayed(()->{
                    if(tag!=liveTag)return;
                    if(closed||!foreground||!voiceBindingCurrent(binding)||!VoiceRecoveryRules.sameOwner(voiceOwner,auth.familyOwner())){endLive();return;}
                    liveRetryPending=false;
                    if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){liveMessage("error","","Microphone permission is off.");return;}
                    connectLive(kind,target,voiceOwner,binding,tag,retries+1);
                },1200);return;
            }
            if("done".equals(state)||"error".equals(state)){liveVoice=null;activeLiveKind="";}
            liveMessage(state,role,value);
        }));
        new Thread(liveVoice,"PingMee Live").start();
    }
    private void liveMessage(String state,String role,String value){
        js("window.nativeLiveEvent?.("+JSONObject.quote(state)+","+JSONObject.quote(role)+","+JSONObject.quote(value)+")");
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        uiFeedback=new UiFeedback(this);if(feedbackSound())uiFeedback.prepare();
        initMarket();auth=new AuthGateway(this);
        if(b==null)ws08TakeWidgetIntent(getIntent());
        auth.setUtilityQueueDrainedListener(owner->runOnUiThread(()->{
            if(!closed&&auth!=null&&!auth.utilitySnapshotEpochV2(owner).isEmpty()){
                js("window.pingmeeUtilityQueueChangedV2?.("+JSONObject.quote(owner)+")");
            }
        }));
        if(!getPreferences(0).getBoolean("gemini_account_migrated",false)){
            clearGeminiAuto();getPreferences(0).edit().putBoolean("gemini_account_migrated",true).apply();
        }
        db=new ReminderStore(this);
        backup=new ReminderBackup(this,auth,db);
        taskRealtime=new TaskRealtime(auth,()->{if(foreground&&!closed&&backup.enabled())refreshPersonalSync();});
        accountEnvelopePrefs=getSharedPreferences("remindai-account",MODE_PRIVATE);
        accountEnvelopePrefs.registerOnSharedPreferenceChangeListener(accountEnvelopeListener);
        if(b==null){takeAlertIntent(getIntent());takeFamilyIntent(getIntent());}
        else{alertTarget.set(b.getLong("pendingAlertTarget",0));String savedFamily=b.getString("pendingFamilyTarget");if(savedFamily!=null)familyTarget.set(Uri.parse(savedFamily));}
        AlertEngine.channel(this);
        tts=new android.speech.tts.TextToSpeech(this,status->speakReady=status==android.speech.tts.TextToSpeech.SUCCESS);
        tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener(){
            private void finish(String name,boolean resume){
                if(name==null||!name.startsWith("ping-turn-"))return;
                try{int id=Integer.parseInt(name.substring(10));runOnUiThread(()->replyDone(id,resume));}
                catch(NumberFormatException ignored){}
            }
            @Override public void onStart(String name){}
            @Override public void onDone(String name){finish(name,true);}
            @Override public void onError(String name){finish(name,true);}
            @Override public void onStop(String name,boolean interrupted){finish(name,false);}
        });
        WebView.setWebContentsDebuggingEnabled(false);
        web=new WebView(this);
        web.setBackgroundColor(0xfffcf9fd);
        WebSettings s=web.getSettings();
        s.setJavaScriptEnabled(true);
        // Local utility history requires DOM storage. Network/file access remains blocked.
        s.setDomStorageEnabled(true);
        // The bundled page owns the theme; avoid WebView forcing a second inversion.
        if(Build.VERSION.SDK_INT>=33)s.setAlgorithmicDarkeningAllowed(false);
        else if(Build.VERSION.SDK_INT>=29)s.setForceDark(WebSettings.FORCE_DARK_OFF);
        s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setBlockNetworkLoads(true);
        s.setJavaScriptCanOpenWindowsAutomatically(false);s.setSupportMultipleWindows(false);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest request){return true;}
            @Override public void onPageFinished(WebView v,String url){
                ws08WebReady=true;ws08DispatchWidget();
                if(!loginIntentRestored){
                    loginIntentRestored=true;
                    handleLoginIntent(getIntent());
                }
                js("window.familyOpenFromNative?.()");
            }
        });
        web.addJavascriptInterface(new UiBridge(),"RemindNative");
        if(Build.VERSION.SDK_INT>=30){
            // Keep the web UI inside the system bars, cutout, and on-screen keyboard.
            getWindow().setDecorFitsSystemWindows(false);
            android.widget.FrameLayout safeFrame=new android.widget.FrameLayout(this);
            safeFrame.setBackgroundColor(0xfffcf9fd);
            safeFrame.addView(web,new android.widget.FrameLayout.LayoutParams(-1,-1));
            safeFrame.setOnApplyWindowInsetsListener((v,insets)->{
                android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars()|
                    android.view.WindowInsets.Type.displayCutout()|android.view.WindowInsets.Type.ime());
                v.setPadding(bars.left,bars.top,bars.right,bars.bottom);
                return android.view.WindowInsets.CONSUMED;
            });
            setContentView(safeFrame);safeFrame.requestApplyInsets();
            safeFrame.post(()->{
                android.view.WindowInsetsController controller=safeFrame.getWindowInsetsController();
                int light=android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                if(controller!=null)controller.setSystemBarsAppearance(light,light);
            });
        }else setContentView(web);
        if(Build.VERSION.SDK_INT>=33){
            backCallback=()->js("window.remindBack?.()");
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,backCallback);
        }
        try(InputStream in=getAssets().open("interface.html"); ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
            web.loadDataWithBaseURL(ORIGIN,new String(out.toByteArray(),StandardCharsets.UTF_8),"text/html","UTF-8",ORIGIN);
        }catch(IOException e){web.loadData("<p>PingMee could not load.</p>","text/html","utf-8");}
    }
    private Dialog dueReminderDialog;
    private android.media.MediaPlayer alarmVoicePreview;
    private void stopAlarmVoicePreview(){
        if(alarmVoicePreview!=null){alarmVoicePreview.release();alarmVoicePreview=null;}
    }
    public void showDueReminder(ReminderStore.Reminder reminder){
        if(reminder==null||db==null||!reminder.owner.equals(db.currentOwner()))return;
        ReminderStore.Reminder active=db.get(reminder.id());
        if(active==null||(reminder.eventType.isEmpty()&&active.rev()!=reminder.rev()))return;
        if(closed||!foreground||isFinishing()||isDestroyed()||!hasWindowFocus()
            ||(dueReminderDialog!=null&&dueReminderDialog.isShowing()))return;
        try{
            ReminderStore.Reminder current=db==null?null:db.get(reminder.id());
            if(current==null||!current.owner.equals(reminder.owner)||current.rev()!=reminder.rev())return;
            Dialog dialog=DueReminderScreen.make(this,reminder,false);
            dialog.setOnDismissListener(d->{if(dueReminderDialog==dialog)dueReminderDialog=null;});
            dialog.show();
            dueReminderDialog=dialog;
            if(dialog.getWindow()!=null)dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT);
        }catch(RuntimeException ignored){
            // A window can lose focus or close between delivery and display. The system notification remains.
        }
    }
    public void closeDueReminder(){
        Dialog dialog=dueReminderDialog;dueReminderDialog=null;
        if(dialog!=null)dialog.dismiss();
    }
    private void refreshFamilyAlarms(){
        if(auth==null||!new FamilyGateway(auth).configured())return;
        final String expectedOwner=auth.familyOwner();if(expectedOwner.isEmpty())return;
        if(FamilyPushSettings.consent(this,expectedOwner)!=null)FamilyRefreshJob.ensurePeriodic(this);else FamilyRefreshJob.cancelPeriodic(this);
        // The foreground auth worker alone may refresh credentials; network-heavy alarm paging runs in the family job.
        if(auth.status().optBoolean("signedIn")){FamilyRefreshJob.enqueue(this);return;}
        try{authWorker.execute(()->{
            try{if(!closed&&expectedOwner.equals(auth.familyOwner())&&auth.familySession(true)!=null&&expectedOwner.equals(auth.familyOwner())){
                FamilyRefreshJob.enqueue(this);FamilyPushSettings.refresh(this,auth);
            }}catch(Exception ignored){}finally{runOnUiThread(()->{if(!closed)js("window.familyOwnerChanged?.()");});}
        });}catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    @Override public void onResume(){super.onResume();initMarket();foreground=true;updateTaskRealtime();invalidateVoiceContextIfChanged();DueReminderScreen.resumed(this);resumeGrantedVoice();AlertEngine.reconcile(this,db);render();js("window.familyOpenFromNative?.()");refreshFamilyAlarms();FamilyPushSettings.refresh(this,auth);refreshCloudProfile();refreshAuth();showPasswordRecovery();authRefreshHandler.removeCallbacks(authRefreshTick);authRefreshHandler.postDelayed(authRefreshTick,60000L);backupHandler.removeCallbacks(backupTick);backupHandler.post(backupTick);showLegacyReminderNotice();}
    private volatile boolean googleAuthAvailable=false;
    private volatile long authProvidersChecked=0;
    private final Handler authRefreshHandler=new Handler(Looper.getMainLooper());
    private final Runnable authRefreshTick=new Runnable(){public void run(){
        if(closed||!foreground)return;
        if(auth!=null&&(auth.status().optBoolean("signedIn")||auth.status().optBoolean("reauthRequired")))refreshAuth();
        if(auth!=null&&auth.status().optBoolean("signedIn"))refreshCloudProfile();
        authRefreshHandler.postDelayed(this,60000L);
    }};
    private void refreshAuth(){
        if(auth==null||!auth.configured()||authBusy||closed)return;
        authBusy=true;
        try{authWorker.execute(()->{
            final String previousBinding=auth.sessionBinding();
            final boolean wasSignedIn=auth.status().optBoolean("signedIn"), wasRetained=auth.status().optBoolean("reauthRequired");
            try{auth.refreshIfNeeded();}
            catch(Exception ignored){}
            finally{authBusy=false;}
            if(!previousBinding.equals(auth.sessionBinding())||wasSignedIn!=auth.status().optBoolean("signedIn")||wasRetained!=auth.status().optBoolean("reauthRequired")){
                final String refreshedBinding=auth.sessionBinding();
                runOnUiThread(()->{
                    if(closed||auth==null||!refreshedBinding.equals(auth.sessionBinding()))return;
                    invalidateVoiceContextIfChanged(true);swipeUndo.clear();closeDueReminder();com.pingmee.app.feature.widget.WidgetLifecycle.invalidate(this);
                    com.pingmee.app.feature.reminder.backup.ReminderBackupJob.cancel(this);
                    if(db!=null)AlertEngine.reconcile(this,db);
                    render();js("window.pingmeeUtilityOwnerChangedV2?.();window.familyOwnerChanged?.();window.voiceOwnerChanged?.(true);window.accountSessionChanged?.()");
                    if(auth.status().optBoolean("signedIn")){refreshCloudProfile();refreshPersonalSync();}
                });
            }
            long now=android.os.SystemClock.elapsedRealtime();
            if(authProvidersChecked==0||now-authProvidersChecked>300_000L){
                try {
                    googleAuthAvailable=auth.googleEnabled();authProvidersChecked=now;
                    runOnUiThread(()->{if(!closed)js("window.accountProvidersChanged?.()");});
                }catch(Exception ignored){}
            }
        });}catch(java.util.concurrent.RejectedExecutionException e){authBusy=false;}
    }
    private void startGoogleAuth(){
        if(closed||!foreground||auth==null||!auth.configured()||authBusy){authMessage("Please try again.");return;}
        authBusy=true;
        try{authWorker.execute(()->{
            boolean enabled=false;
            String reason="Google sign-in is unavailable. Use your email instead.";
            try{enabled=auth.googleEnabled();}catch(Exception e){reason="Could not connect. Check your internet and try again.";}
            final boolean ready=enabled;
            final String feedback=reason;
            runOnUiThread(()->{
                authBusy=false;
                if(closed||!foreground)return;
                if(!ready){googleAuthAvailable=false;authMessage(feedback);return;}
                try{auth.start();authMessage("Finish signing in in your browser, then return to PingMee.");}
                catch(Exception e){authMessage("Could not open Google sign-in. Try again.");}
            });
        });}catch(java.util.concurrent.RejectedExecutionException e){authBusy=false;authMessage("Please try again.");}
    }
    private void clearGeminiAuto(){
        var prefs=getPreferences(0);
        try{JSONObject settings=new JSONObject(prefs.getString("ui_settings","{}"));
            if(settings.optBoolean("geminiAuto",false))prefs.edit().putString("ui_settings",settings.put("geminiAuto",false).toString()).commit();
        }catch(org.json.JSONException ignored){}
    }
    private void changeAuth(String action,String email,String password){
        if(closed||!foreground||auth==null||!auth.configured()||authBusy){authMessage("Please try again.");return;}
        authBusy=true;
        try{authWorker.execute(()->{
            String result;
            try{
                if("logout".equals(action)){if(!com.pingmee.app.feature.auth.AuthSessionGate.matches(password,auth.sessionBinding()))throw new IllegalStateException("Account changed");familyTarget.set(null);FamilyRefreshJob.cancel(this);FamilyPushSettings.disable(this,auth);boolean revoked=auth.signOut(password);FamilyAlarmReceiver.clear(this);clearGeminiAuto();result=revoked?"Signed out.":"Signed out on this device. Server session revocation was not confirmed.";}
                else if("delete_account".equals(action)){
                    String owner=email;String status=auth.requestAccountDeletion(owner,password);
                    // The historical queue is request-only; no completion proof or local purge here.
                    result="in_review".equals(status)?"Deletion request is under review. Account deletion is not yet confirmed.":"Deletion request received. Account deletion is pending; it has not been completed.";
                }
                else if("deletion_status".equals(action)){
                    String state=auth.readAccountDeletionStatus(email,password);
                    result="in_review".equals(state)?"Deletion request is under review. Deletion is not confirmed.":"pending".equals(state)?"Deletion request is pending. Deletion is not confirmed.":"No deletion request is currently recorded for this signed-in account.";
                }
                else if("verify_signup".equals(action)){auth.verifySignupCode(email,password);result="Signed in.";}
                else if("resend_signup".equals(action)){auth.resendSignupCode(email);result="If your email is awaiting confirmation, a new message is on its way.";}
                else if("forgot_password".equals(action)){auth.forgotPassword(email);result="Check your email for a password reset link.";}

                else if("signin".equals(action)||"signup".equals(action)){
                    boolean create="signup".equals(action);
                    String status=auth.email(create,email,password);
                    result="check_email".equals(status)?"Check your email to confirm, then sign in.":"Signed in.";
                }else result="Unsupported authentication action.";
            }catch(AuthGateway.Rejected e){
                result="deletion_status".equals(action)?(e.code==401||e.code==403?"Sign in again to check deletion status. Last known receipt is preserved.":"Could not check deletion status. Last known receipt is preserved."):AuthPolicy.rejectedMessage(action,e.code);
            }catch(IllegalArgumentException e){result="Check the email, password or verification code and try again.";
            }catch(Exception e){result="deletion_status".equals(action)?"Deletion status unavailable. Last known receipt is preserved. Contact support if a recorded request is missing.":"delete_account".equals(action)?"Deletion status unknown. Your account has not been confirmed deleted. Retry or contact PingMee support if the request status conflicts.":"Could not connect. Check your internet and try again.";}
            finally{authBusy=false;}
            if(("deletion_status".equals(action)||"delete_account".equals(action))&&!com.pingmee.app.feature.auth.AuthSessionGate.matches(password,auth.sessionBinding()))result="Account changed. Open account settings again.";
            authMessage(result);
        });}catch(java.util.concurrent.RejectedExecutionException e){authBusy=false;authMessage("Please try again.");}
    }
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putLong("pendingAlertTarget",alertTarget.get());Uri target=familyTarget.get();if(target!=null)b.putString("pendingFamilyTarget",target.toString());}
    @Override protected void onPause(){
        authRefreshHandler.removeCallbacks(authRefreshTick);
        backupHandler.removeCallbacks(backupTick);
        stopAlarmVoicePreview();
        DueReminderScreen.paused(this);closePersonalConflict();
        boolean interrupted=recognizer!=null||sessionLocale!=null;
        clearVoiceSession();
        foreground=false;updateTaskRealtime();voiceContextEpoch.incrementAndGet();
        if(replyTurn>0){replyDone(replyTurn,false);if(tts!=null)tts.stop();}
        if(recognizer!=null)stopVoice();
        if(interrupted&&pendingVoice==null)voiceStatus("Tap to continue.","paused");
        if(liveVoice!=null||liveRetryPending){endLive();liveMessage("done","","Live stopped when the app left the foreground.");}
        if(tts!=null)tts.stop();
        if(uiFeedback!=null)uiFeedback.stop();
        super.onPause();
    }
    private static final int PROFILE_PHOTO_REQUEST=6213;
    private String photoPickOwner="",photoPickBinding="";
    private int photoPickTag=0;
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode!=PROFILE_PHOTO_REQUEST)return;
        int tag=photoPickTag;String owner=photoPickOwner,binding=photoPickBinding;
        photoPickTag=0;photoPickOwner="";photoPickBinding="";
        if(tag<=0||!photoBinding(owner,binding))return;
        if(resultCode!=RESULT_OK||data==null||data.getData()==null){sendProfilePhoto(tag,owner,binding,null,"cancelled");return;}
        runProfilePhoto(tag,owner,binding,"upload",data.getData());
    }
    private boolean photoBinding(String owner,String binding){
        return !closed&&auth!=null&&owner!=null&&!owner.isEmpty()&&owner.equals(auth.familyOwner())&&binding!=null&&!binding.isEmpty()&&binding.equals(auth.sessionBinding());
    }
    private void sendProfilePhoto(int tag,String owner,String binding,String image,String error){
        runOnUiThread(()->{if(photoBinding(owner,binding))js("window.profilePhotoResult?.("+tag+","+JSONObject.quote(owner)+","+JSONObject.quote(binding)+","+(image==null?"null":JSONObject.quote(image))+","+(error==null?"null":JSONObject.quote(error))+")");});
    }
    private void runProfilePhoto(int tag,String owner,String binding,String operation,Uri input){
        try{authWorker.execute(()->{
            if(!photoBinding(owner,binding))return;
            try{
                byte[] encoded=input==null?null:ProfilePhoto.jpeg(getContentResolver(),input,getCacheDir());
                if(!photoBinding(owner,binding))return;
                String image=ProfilePhoto.run(auth,owner,binding,operation,encoded);
                sendProfilePhoto(tag,owner,binding,image,null);
            }catch(ProfilePhoto.PreparationError error){sendProfilePhoto(tag,owner,binding,null,error.code());}
            catch(Exception error){sendProfilePhoto(tag,owner,binding,null,"unavailable");}
        });}catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    @Override public void onDestroy(){
        authRefreshHandler.removeCallbacks(authRefreshTick);
        if(accountEnvelopePrefs!=null)accountEnvelopePrefs.unregisterOnSharedPreferenceChangeListener(accountEnvelopeListener);
        closePersonalConflict();
        backupHandler.removeCallbacks(backupTick);if(taskRealtime!=null)taskRealtime.close();if(backup!=null)backup.close();
        if(Build.VERSION.SDK_INT>=33&&backCallback!=null)getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backCallback);
        closed=true;voiceContextEpoch.incrementAndGet();endLive();authWorker.shutdownNow();if(auth!=null)auth.close();stopVoice();if(tts!=null)tts.shutdown();db.close();
        if(web!=null){web.removeJavascriptInterface("RemindNative");((ViewGroup)web.getParent()).removeView(web);web.destroy();web=null;}
        if(uiFeedback!=null)uiFeedback.close();
        super.onDestroy();
    }
    @Override public void onBackPressed(){js("window.remindBack?.()");}
    private void js(String script){if(!closed && web!=null)web.evaluateJavascript(script,null);}
    private void render(){
        try{boolean privacy=new JSONObject(getPreferences(0).getString("ui_settings","{}")).optBoolean("privacy",false);com.pingmee.app.feature.widget.WidgetLifecycle.setPrivacy(this,privacy);}catch(Exception ignored){com.pingmee.app.feature.widget.WidgetLifecycle.invalidate(this);}
        js("window.pingmeeUtilityOwnerChangedV2?.();window.voiceOwnerChanged?.();window.refreshNative?.()");
    }
    private void toast(String s){Toast.makeText(this,NativeCopy.text(this,s),Toast.LENGTH_LONG).show();}
    private int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private void pad(LinearLayout l,int a,int b){l.setPadding(dp(a),dp(b),dp(a),dp(b));}
    private TextView txt(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    private void add(LinearLayout l,android.view.View v,int gap){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(gap);l.addView(v,p);}
    private String date(long ts){return DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT).format(new Date(ts));}
    private ScrollView wrapForm(LinearLayout form){ScrollView f=new ScrollView(this);f.addView(form);return f;}
    private static String oneOf(String value,String... allowed){
        for(String a:allowed)if(a.equals(value))return a;throw new IllegalArgumentException("Choose a valid option.");
    }
    private static String lang(String value){return oneOf(value,"en-US","en-GB","hi-IN","en-IN","ru-RU","es-ES","fr-FR","de-DE","ar-SA","pt-BR","ja-JP","ko-KR","zh-CN","bn-IN","ta-IN","te-IN","id-ID","mr-IN","gu-IN","kn-IN","ml-IN","pa-IN","or-IN","as-IN","ur-IN");}
    private volatile JSONArray lastSavedAlerts=new JSONArray();
    private volatile String lastSavedAlertsBinding="";
    private static String scopedPreference(String key,String owner){return key+":owner:"+owner;}
    private void scheduleSaved(ReminderStore store,java.util.List<Long> ids) throws JSONException {
        final String owner=store.currentOwner(),binding=auth.utilitySessionLeaseV3();
        if(!auth.localActionCurrent(owner,binding))return;
        JSONArray results=new JSONArray();
        for(long id:ids)results.put(new JSONObject().put("id",Long.toString(id))
            .put("status",AlertEngine.schedule(this,store.get(id))));
        if(auth.localActionCurrent(owner,binding)){lastSavedAlertsBinding=binding;lastSavedAlerts=results;}
    }
    private static String ws08ScheduleVersion(List<ReminderStore.Reminder> rows){
        List<String> parts=new ArrayList<>();
        for(ReminderStore.Reminder r:rows)parts.add(r.id()+"|"+r.rev()+"|"+r.state()+"|"+r.due()+"|"+r.anchor+"|"+r.repeat+"|"+r.zone+"|"+r.advanceDays);
        return SmartPlanner.scheduleVersion(parts);
    }
    private org.json.JSONObject snapshot() throws JSONException{
        JSONObject root=new JSONObject();
        JSONArray tasks=new JSONArray(),events=new JSONArray(),history=new JSONArray();
        final String ws08Binding=auth==null?"":auth.sessionBinding();
        ZoneId zone=ZoneId.systemDefault();
        final String snapshotOwner=currentVoiceOwner();
        final String actionBinding=auth==null?"":auth.utilitySessionLeaseV3();
        final long snapshotEpoch=voiceContextEpoch.get();
        final String snapshotBinding=voiceBinding();
        boolean verified=false;
        try(ReminderStore store=new ReminderStore(MainActivity.this,snapshotOwner,actionBinding)){
            java.util.List<ReminderStore.Reminder> scoped=snapshotOwner.isEmpty()?java.util.Collections.emptyList():store.voiceSnapshot(snapshotOwner);
            root.put("ws08ScheduleVersion",ReminderStore.scheduleVersion(scoped));
            for(ReminderStore.Completion h:store.completionHistory(snapshotOwner)){
                LocalDateTime due=Instant.ofEpochMilli(h.due).atZone(zone).toLocalDateTime(),completed=Instant.ofEpochMilli(h.completedAt).atZone(zone).toLocalDateTime();
                history.put(new JSONObject().put("id",Long.toString(h.id)).put("revision",h.revision).put("title",h.title).put("type",h.eventType).put("dueDate",due.toLocalDate().toString()).put("date",completed.toLocalDate().toString()).put("time",completed.toLocalTime().truncatedTo(java.time.temporal.ChronoUnit.MINUTES).toString()).put("completedAt",h.completedAt));
            }
            for(ReminderStore.Reminder r:scoped){
                boolean event=!r.eventType.isEmpty();
                LocalDateTime local=Instant.ofEpochMilli(event?r.anchor:r.due()).atZone(event?ZoneId.of(r.zone):zone).toLocalDateTime();
                JSONObject item=new JSONObject().put("id",Long.toString(r.id())).put("title",r.title())
                    .put("notes",r.notes).put("alarmSpokenType",!event&&r.alarm.spokenType()).put("alarmVoice",!event&&r.alarm.voice()).put("alarmMode",!event&&r.alarm.alarm()).put("alarmFullScreenPreference",r.alarm.fullScreen()).put("date",local.toLocalDate().toString()).put("time",local.toLocalTime().truncatedTo(java.time.temporal.ChronoUnit.MINUTES).toString())
                    .put("ws08Revision",r.rev()).put("ws08AnchorDate",Instant.ofEpochMilli(r.anchor).atZone(ZoneId.of(r.zone)).toLocalDate().toString()).put("category",r.category).put("done",r.state().equals("done")).put("status",r.state()).put("alarmSchedule",AlertEngine.lastSchedule(this,r))
                    .put("repeat",r.repeat.equals("Once")?"none":r.repeat.toLowerCase(Locale.ROOT))
                    .put("priority",r.priority.equals("Normal")?"medium":r.priority.toLowerCase(Locale.ROOT));
                if(event){events.put(item.put("type",r.eventType).put("advanceDays",r.advanceDays).put("nextDate",Instant.ofEpochMilli(r.due()).atZone(ZoneId.of(r.zone)).toLocalDate().plusDays(r.advanceDays).toString()));}
                else tasks.put(item);
            }
            verified=!snapshotOwner.isEmpty()&&snapshotOwner.equals(store.currentOwner())&&snapshotOwner.equals(currentVoiceOwner())&&snapshotEpoch==voiceContextEpoch.get()&&voiceBindingCurrent(snapshotBinding);
        }catch(IllegalStateException scopeChanged){verified=false;}
        if(verified&&auth!=null&&!ws08Binding.isEmpty()&&ws08Binding.equals(auth.sessionBinding()))root.put("reminderOwnerVerified",snapshotOwner).put("ws08SessionBinding",ws08Binding).put("ws08CompletionHistory",history).put("ws08HistoryScope","device-explicit-only");
        else{tasks=new JSONArray();events=new JSONArray();}
        String saved=getPreferences(0).getString("ui_settings","{}");
        JSONObject settings=new JSONObject(saved), details=new JSONObject();
        settings.remove("profileName");settings.remove("profileCountry");settings.remove("seenAlerts");
        if(auth!=null&&auth.localActionCurrent(snapshotOwner,actionBinding))settings.put("seenAlerts",new JSONArray(getPreferences(0).getString(scopedPreference("seen-alerts",snapshotOwner),"[]")));
        try{if(auth!=null)details=auth.profileDetails(settings);}catch(Exception ignored){}
        if(!snapshotOwner.equals(currentVoiceOwner())||snapshotEpoch!=voiceContextEpoch.get()||!voiceBindingCurrent(snapshotBinding)||auth==null||!ws08Binding.equals(auth.sessionBinding())){
            root.remove("reminderOwnerVerified");root.remove("ws08SessionBinding");root.remove("ws08CompletionHistory");root.remove("ws08HistoryScope");tasks=new JSONArray();events=new JSONArray();
        }
        if(!verified||auth==null||!auth.localActionCurrent(snapshotOwner,actionBinding))return new JSONObject().put("error","Account unavailable or changed.");
        root.put("actionBinding",actionBinding);
        JSONObject result=root.put("legacyReminderQuarantined",db.legacyQuarantineCount()>0).put("personalSyncNeedsReview",personalSyncNeedsReview(snapshotOwner)).put("personalArchiveAvailable",personalArchiveAvailable(snapshotOwner,actionBinding)).put("lastSavedAlerts",actionBinding.equals(lastSavedAlertsBinding)?lastSavedAlerts:new JSONArray()).put("stagedCloudEnabled",AuthGateway.STAGED_CLOUD_ENABLED).put("offlineRelease",auth==null||!auth.configured()).put("alarmModeSupported",true).put("alarmVoiceAvailable",AlarmVoice.available(this)).put("alarmFullScreen",AlarmMode.fullScreenAllowed(this)).put("checklists",new JSONArray(getPreferences(0).getString(scopedPreference("smart_checklists",snapshotOwner),"[]"))).put("tasks",tasks).put("events",events).put("settings",settings).put("profileDetails",details).put("profileTimeZone",java.time.ZoneId.systemDefault().getId())
            .put("ws08FormatLocale",MarketDefaults.formattingLocale(getResources().getConfiguration().getLocales().get(0).toLanguageTag(),marketRegion)).put("marketRegion",marketRegion).put("marketLanguage",marketLanguage).put("marketNeedsChoice",marketNeedsChoice).put("weekStartsOn",weekStartsOn).put("clock24",android.text.format.DateFormat.is24HourFormat(this))
            .put("notifications",AlertEngine.allowed(this)).put("exact",AlertEngine.exact(this))
            .put("appNotifications",getSystemService(NotificationManager.class).areNotificationsEnabled())
            .put("batterySaver",getSystemService(PowerManager.class).isPowerSaveMode())
            .put("systemDark",(getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES);
        return auth.localActionCurrent(snapshotOwner,actionBinding)?result:new JSONObject().put("error","Account changed.");
    }
    private boolean personalArchiveAvailable(String owner,String binding){
        if(auth==null||db==null||!auth.status().optBoolean("signedIn")||!owner.equals(auth.backupOwner()))return false;
        try{
            return com.pingmee.app.feature.reminder.data.PersonalReminderConflict.hasRecoverableArchive(db,owner,()->auth.localActionCurrent(owner,binding));
        }catch(RuntimeException unavailable){return false;}
    }
    private boolean personalSyncNeedsReview(String owner){
        if(auth==null||db==null||backup==null||!backup.enabled()||!owner.equals(auth.backupOwner()))return false;
        try{return db.personalQueueCounts(owner)[1]>0;}catch(RuntimeException unavailable){return false;}
    }
    private volatile String lastAssistantSave="";
    private volatile String lastAssistantOwner="";
    private final Map<Long,ReminderStore.Reminder[]> swipeUndo = new LinkedHashMap<>();
    private final class UiBridge {
        @JavascriptInterface public void reviewPersonalSync(String binding){
            if(auth==null)return;
            String owner=auth.backupOwner();
            runOnUiThread(()->{
                if(!closed&&foreground&&auth.localActionCurrent(owner,binding)&&personalSyncNeedsReview(owner))showPersonalConflicts(owner);
            });
        }
        @JavascriptInterface public void reviewPersonalArchive(String binding){if(auth==null)return;String owner=auth.utilityOwner();runOnUiThread(()->showPersonalArchive(owner,binding));}
        @JavascriptInterface public void refreshTaskIcons(){runOnUiThread(()->{
            if(closed||auth==null||!auth.configured())return;
            if(taskIconSync==null)taskIconSync=new TaskIconSync(MainActivity.this,auth);
            taskIconSync.refresh(result->runOnUiThread(()->{
                if(!closed)js("window.taskIconCatalogUpdated?.("+result.toString()+")");
            }));
        });}
        @JavascriptInterface public String voiceOwner(){return currentVoiceOwner();}
        @JavascriptInterface public String voiceSession(){return voiceSessionKey();}
        @JavascriptInterface public String accountInfo(){
            if(auth==null)return "{}";
            try{return auth.status().put("googleEnabled",googleAuthAvailable).toString();}
            catch(org.json.JSONException ignored){return auth.status().toString();}
        }
        @JavascriptInterface public String takeFamilyTarget(){
            if(closed||!foreground)return "";Uri target=familyTarget.getAndSet(null);return FamilyAlarmReceiver.openTarget(MainActivity.this,target);
        }
        @JavascriptInterface public String familySessionBinding(){return auth==null?"":auth.sessionBinding();}
        @JavascriptInterface public String familyPushStatus(){return auth==null?"off":FamilyPushSettings.status(MainActivity.this,auth.familyOwner());}
        @JavascriptInterface public void familyPushEnable(boolean enabled,String requestedOwner,String requestedBinding){runOnUiThread(()->{
            if(closed||!foreground||auth==null||authBusy||requestedOwner==null||requestedOwner.isEmpty()||!requestedOwner.equals(auth.familyOwner())||!com.pingmee.app.feature.auth.AuthSessionGate.matches(requestedBinding,auth.sessionBinding())||!FamilyPushSettings.available(MainActivity.this))return;
            if(enabled){
                if(!auth.status().optBoolean("signedIn"))return;
                new AlertDialog.Builder(MainActivity.this).setTitle("Family notifications")
                    .setMessage("Enable background family reminder updates for this signed-in account on this phone? You can turn them off anytime.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Enable",(d,w)->{
                        if(!requestedOwner.equals(auth.familyOwner())||!com.pingmee.app.feature.auth.AuthSessionGate.matches(requestedBinding,auth.sessionBinding())||!auth.status().optBoolean("signedIn"))return;
                        FamilyPushSettings.enable(MainActivity.this,requestedOwner);js("window.familyPushChanged?.()");
                    }).show();
            }else try{authWorker.execute(()->{if(!requestedOwner.equals(auth.familyOwner())||!com.pingmee.app.feature.auth.AuthSessionGate.matches(requestedBinding,auth.sessionBinding()))return;FamilyPushSettings.disable(MainActivity.this,auth);runOnUiThread(()->js("window.familyPushChanged?.()"));});}catch(java.util.concurrent.RejectedExecutionException ignored){}
        });}
        @JavascriptInterface public boolean familyConfigured(){
            return auth!=null&&new FamilyGateway(auth).configured();
        }
        @JavascriptInterface public void familyCall(int tag,String action,String input,String requestedOwner,String requestedBinding){
            if(closed||!foreground||tag<=0||action==null||input==null||input.length()>6000
                ||!action.matches("list_groups|create_group|join|join_code|invite|code|rotate_code|members|allow|revoke|assign|list_tasks|task_info|done|decline|cancel|leave|remove_member|reschedule|get_task"))return;
            if(requestedOwner==null||requestedOwner.isEmpty()||auth==null||!requestedOwner.equals(auth.familyOwner())||!com.pingmee.app.feature.auth.AuthSessionGate.matches(requestedBinding,auth.sessionBinding())){
                runOnUiThread(()->{if(!closed)js("window.familyResult?.("+tag+",null,\"unauthorized\")");});return;
            }
            try{authWorker.execute(()->{
                String result="null",error="null";
                try{
                    if(requestedOwner.isEmpty()||!requestedOwner.equals(auth.familyOwner())||!com.pingmee.app.feature.auth.AuthSessionGate.matches(requestedBinding,auth.sessionBinding()))throw new java.io.IOException("unauthorized");
                    FamilyGateway family=new FamilyGateway(auth,true,requestedOwner,requestedBinding);
                    Object payload=family.call(action,new JSONObject(input));
                    if("list_tasks".equals(action)||"get_task".equals(action))FamilyRefreshJob.enqueue(MainActivity.this);
                    if(action.matches("done|decline|cancel|revoke|allow|join|join_code|assign|leave|remove_member|reschedule")){
                        if(payload instanceof JSONObject ack&&ack.optBoolean("ok",false))FamilyAlarmReceiver.cancelAcknowledged(MainActivity.this,requestedOwner,ack.optJSONArray("cancelled_keys"));
                        if(action.matches("done|decline")&&payload instanceof JSONObject ack&&ack.optBoolean("ok",false))FamilyAlarmReceiver.cancelAcknowledged(MainActivity.this,requestedOwner,new JSONArray().put(new JSONObject(input).optString("task_key")));
                        FamilyRefreshJob.enqueue(MainActivity.this);
                    }
                    if(!requestedOwner.equals(auth.familyOwner())||!com.pingmee.app.feature.auth.AuthSessionGate.matches(requestedBinding,auth.sessionBinding()))throw new java.io.IOException("unauthorized");
                    result=new JSONObject().put("data",payload).toString();
                }catch(Exception problem){
                    String kind=problem.getMessage();
                    error=JSONObject.quote("denied".equals(kind)||"invalid".equals(kind)||"unauthorized".equals(kind)?kind:"unavailable");
                }
                final String response=result,failure=error;
                runOnUiThread(()->{if(!closed&&auth!=null&&requestedOwner.equals(auth.familyOwner())&&!(!com.pingmee.app.feature.auth.AuthSessionGate.matches(requestedBinding,auth.sessionBinding())))js("window.familyResult?.("+tag+","+response+","+failure+")");});
            });}catch(java.util.concurrent.RejectedExecutionException ignored){}
        }
        @JavascriptInterface public boolean profilePhotoAvailable(){return auth!=null&&auth.configured()&&AuthGateway.STAGED_CLOUD_ENABLED;}
        @JavascriptInterface public void profilePhoto(int tag,String operation,String owner,String binding){
            if(tag<=0||!photoBinding(owner,binding)||operation==null||!operation.matches("load|pick|remove"))return;
            if(!"pick".equals(operation)){runProfilePhoto(tag,owner,binding,operation,null);return;}
            runOnUiThread(()->{
                if(!photoBinding(owner,binding))return;
                if(photoPickTag!=0){sendProfilePhoto(tag,owner,binding,null,"unavailable");return;}
                photoPickTag=tag;photoPickOwner=owner;photoPickBinding=binding;
                Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/jpeg","image/png","image/webp"});
                try{startActivityForResult(pick,PROFILE_PHOTO_REQUEST);}catch(Exception ignored){
                    photoPickTag=0;photoPickOwner="";photoPickBinding="";sendProfilePhoto(tag,owner,binding,null,"unavailable");
                }
            });
        }
        @JavascriptInterface public void googleAccount(){runOnUiThread(()->startGoogleAuth());}
        @JavascriptInterface public void emailAccount(String action,String email,String password){
            if(!"signin".equals(action)&&!"signup".equals(action)&&!"logout".equals(action))return;
            runOnUiThread(()->changeAuth(action,email,password));
        }
        @JavascriptInterface public void forgotPassword(String email){
            runOnUiThread(()->changeAuth("forgot_password",email,""));
        }
        @JavascriptInterface public void checkDeletionStatus(String renderedBinding){
            runOnUiThread(()->{
                if(!AuthGateway.STAGED_CLOUD_ENABLED){authMessage("Deletion status is unavailable until backend acceptance.");return;}
                if(closed||!foreground||authBusy||auth==null||!auth.status().optBoolean("signedIn")){authMessage("Sign in again to check deletion status.");return;}
                if(!com.pingmee.app.feature.auth.AuthSessionGate.matches(renderedBinding,auth.sessionBinding())){authMessage("Account changed. Open account settings again.");return;}
                changeAuth("deletion_status",auth.familyOwner(),renderedBinding);
            });
        }
        @JavascriptInterface public void deleteAccount(String renderedBinding){
            runOnUiThread(()->{
                if(!AuthGateway.STAGED_CLOUD_ENABLED){authMessage("Account deletion request is unavailable in this testing build until backend acceptance.");return;}
                if(closed||!foreground||authBusy||auth==null||!auth.status().optBoolean("signedIn")){authMessage("Sign in again before requesting deletion.");return;}
                if(!com.pingmee.app.feature.auth.AuthSessionGate.matches(renderedBinding,auth.sessionBinding())){authMessage("Account changed. Request deletion again from the correct account.");return;}
                final String confirmedOwner=auth.familyOwner(), confirmedBinding=renderedBinding;
                new android.app.AlertDialog.Builder(MainActivity.this).setTitle("Request account deletion")
                    .setMessage("This requests permanent deletion of your account. A request is not confirmation that deletion is complete.")
                    .setNegativeButton("Cancel",(d,w)->authMessage("Deletion cancelled."))
                    .setOnCancelListener(d->authMessage("Deletion cancelled."))
                    .setPositiveButton("Request deletion",(d,w)->{
                        if(!confirmedOwner.isEmpty()&&confirmedOwner.equals(auth.familyOwner()))changeAuth("delete_account",confirmedOwner,confirmedBinding);
                        else authMessage("Account changed. Request deletion again from the correct account.");
                    }).show();
            });
        }
        @JavascriptInterface public String utilityOwner(){return auth==null?"":auth.utilityOwner();}
        @JavascriptInterface public String utilitySessionLeaseV3(){return closed||auth==null?"":auth.utilitySessionLeaseV3();}
        @JavascriptInterface public String utilityQueueStatusV3(String owner){return closed||auth==null?"unavailable":auth.utilityQueueStatusV3(owner);}
        @JavascriptInterface public int utilityCloudQueueCount(String owner){return auth==null?-1:auth.pendingUtilityCount(owner);}
        @JavascriptInterface public String utilitySnapshotEpochV2(String owner){
            return closed||auth==null?"":auth.utilitySnapshotEpochV2(owner);
        }
        @JavascriptInterface public boolean readUtilityV2(String owner,String kind,String after,String requestId){
            if(closed||auth==null||requestId==null||!requestId.matches("[A-Za-z0-9_-]{1,80}")
                ||after==null||after.length()>36||!("expense".equals(kind)||"note".equals(kind)))return false;
            AuthGateway gateway=auth;
            String epoch=gateway.utilitySnapshotEpochV2(owner);
            if(epoch.isEmpty()||!utilityPullRunning.compareAndSet(false,true))return false;
            try{
                authWorker.execute(()->{
                    JSONObject result=null;
                    try{
                        if(epoch.equals(gateway.utilitySnapshotEpochV2(owner))){
                            result=gateway.readUtilityV2(owner,kind,after.isEmpty()?null:after);
                        }
                    }catch(Exception ignored){}
                    JSONObject page=result;
                    runOnUiThread(()->{
                        utilityPullRunning.set(false);
                        String payload=page!=null&&epoch.equals(gateway.utilitySnapshotEpochV2(owner))
                            ?page.toString():"null";
                        js("window.pingmeeUtilityPageV2?.("+JSONObject.quote(requestId)+","
                            +JSONObject.quote(owner)+","+JSONObject.quote(kind)+","
                            +JSONObject.quote(after)+","+payload+")");
                    });
                });
                return true;
            }catch(java.util.concurrent.RejectedExecutionException ignored){
                utilityPullRunning.set(false);
                return false;
            }
        }
        private String ws08ExpenseCurrency(JSONObject data) {
            String code=data.optString("currency_code",data.optString("currency",""));
            if(!code.matches("[A-Z]{3}") || (data.has("currency") && !code.equals(data.optString("currency")))) throw new IllegalArgumentException("Currency needs verification");
            return java.util.Currency.getInstance(code).getCurrencyCode();
        }
        /** No quote provider has been approved. Never fabricate or fetch rates from WebView. */
        @JavascriptInterface public String ws08ApprovedFxQuote(){return "null";}
        @JavascriptInterface public String ws08FocusClock(){
            try {
                int boot=android.provider.Settings.Global.getInt(getContentResolver(), android.provider.Settings.Global.BOOT_COUNT);
                return new JSONObject().put("boot",Integer.toString(boot)).put("elapsed",android.os.SystemClock.elapsedRealtime()).toString();
            }catch(Exception ignored){return "null";}
        }
        @JavascriptInterface public boolean utilitySyncForOwnerLeaseV3(String owner,String lease,String op,String payload){
            if(closed||auth==null||!auth.configured()||owner==null||owner.isEmpty()||!owner.equals(auth.utilityOwner())||"guest".equals(owner)||payload==null||payload.length()>4096)return false;
            try{
                JSONObject d=new JSONObject(payload), data;
                switch(op){
                    case "insert_expense", "edit_expense" -> data=new JSONObject().put("id",d.optString("id")).put("title",d.optString("title")).put("amount",d.getDouble("amount")).put("spent_on",d.optString("date")).put("category",d.optString("cat","general")).put("currency_code",ws08ExpenseCurrency(d));
                    case "insert_note", "edit_note" -> data=new JSONObject().put("id",d.optString("id")).put("content",d.optString("text"));
                    case "delete_note", "delete_expense" -> data=new JSONObject().put("id",d.optString("id"));
                    default -> {return false;}
                }
                if(d.has("mutation_id"))data.put("mutation_id",d.getString("mutation_id"));
                return auth.syncUtilityForLeaseV3(owner,lease,op,data);
            }catch(Exception ignored){return false;}
        }

        @JavascriptInterface public void signupCode(String action,String email,String code){
            if("verify".equals(action))
                runOnUiThread(()->changeAuth("verify_signup",email,code));
            else if("resend".equals(action))
                runOnUiThread(()->changeAuth("resend_signup",email,""));
        }

        @JavascriptInterface public String takeAlertTarget(){
            long id=alertTarget.getAndSet(0);
            return id==0?"":Long.toString(id);
        }
        @JavascriptInterface public void onlineReminderTurn(int id,String text){}
        @JavascriptInterface public void onlineReminderTurnBound(int id,String text,String binding){if(auth==null)return;String owner=auth.utilityOwner();runOnUiThread(()->{if(auth.localActionCurrent(owner,binding))onlineReminder(id,text);});}
        @JavascriptInterface public boolean liveEnabled(){return !closed&&GeminiSession.enabled(auth);}
        @JavascriptInterface public void liveStart(String kind,String target){}
        @JavascriptInterface public void liveStartBound(String kind,String target,String binding){if(auth==null)return;String owner=auth.utilityOwner();runOnUiThread(()->{if(auth.localActionCurrent(owner,binding))startLive(kind,target);});}
        @JavascriptInterface public void liveStop(){runOnUiThread(()->endLive());}
        @JavascriptInterface public String state(){
            try{return snapshot().toString();}catch(RuntimeException|JSONException e){return "{\"error\":\"Could not read your reminders.\"}";}
        }
        @JavascriptInterface public String write(String action,String input){return "Account changed. Reopen this screen.";}
        @JavascriptInterface public String writeBound(String action,String input,String binding){
            if(closed||auth==null||action==null||input==null||input.length()>8000)return "Request unavailable.";
            final String owner=auth.utilityOwner();
            if(!auth.localActionCurrent(owner,binding))return "Account changed. Reopen this screen.";
            try(ReminderStore store=new ReminderStore(MainActivity.this,owner,binding)){
                JSONObject data=new JSONObject(input);
                ReminderStore.Reminder r=store.get(data.optLong("id",-1));
                if(java.util.Set.of("save","delete","done","undoDone").contains(action)&&data.has("id")&&!data.isNull("id")&&!data.optString("id").isEmpty()&&r==null)return "This reminder no longer exists.";
                switch(action){
                    case "saveChecklist" -> {
                        String title=data.optString("title").trim();JSONArray inputSteps=data.optJSONArray("steps");
                        if(title.isEmpty()||title.length()>120||inputSteps==null||inputSteps.length()<1||inputSteps.length()>10)return "Add a title and up to 10 steps.";
                        JSONArray steps=new JSONArray();
                        for(int i=0;i<inputSteps.length();i++){
                            String step=inputSteps.optString(i).trim();
                            if(step.isEmpty()||step.length()>120)return "Every step needs 1 to 120 characters.";
                            steps.put(new JSONObject().put("text",step).put("done",false));
                        }
                        JSONArray lists=new JSONArray(getPreferences(0).getString(scopedPreference("smart_checklists",owner),"[]"));
                        if(lists.length()>=60)return "Remove an old checklist before creating another.";
                        lists.put(new JSONObject().put("id",UUID.randomUUID().toString()).put("title",title).put("steps",steps));
                        if(!auth.localActionCurrent(owner,binding)||!getPreferences(0).edit().putString(scopedPreference("smart_checklists",owner),lists.toString()).commit())return "Could not save the checklist.";
                    }
                    case "toggleChecklist", "deleteChecklist" -> {
                        String id=data.optString("checklist");
                        JSONArray lists=new JSONArray(getPreferences(0).getString(scopedPreference("smart_checklists",owner),"[]"));
                        int index=-1;for(int i=0;i<lists.length();i++)if(id.equals(lists.getJSONObject(i).optString("id"))){index=i;break;}
                        if(index<0)return "This checklist no longer exists.";
                        if(action.equals("deleteChecklist"))lists.remove(index);
                        else {
                            JSONArray steps=lists.getJSONObject(index).getJSONArray("steps");int at=data.optInt("index",-1);
                            if(at<0||at>=steps.length())return "This step no longer exists.";
                            JSONObject step=steps.getJSONObject(at);step.put("done",!step.optBoolean("done"));
                        }
                        if(!auth.localActionCurrent(owner,binding)||!getPreferences(0).edit().putString(scopedPreference("smart_checklists",owner),lists.toString()).commit())return "Could not save the change.";
                    }
                    case "undoAssistant" -> {
                        if(lastAssistantSave.isEmpty()||!voiceSessionCurrent(data.optString("lease"))||!VoiceRecoveryRules.sameOwner(lastAssistantOwner,currentVoiceOwner()))return "There is nothing to undo for this account.";
                        long id=Long.parseLong(lastAssistantSave); ReminderStore.Reminder item=store.get(id);
                        if(item==null||item.rev()!=1||!item.state().equals("pending"))return "This reminder has already changed. Manage it in Tasks.";
                        if(!store.deleteVoiceBatch(lastAssistantOwner,java.util.List.of(id),()->voiceSessionCurrent(data.optString("lease"))))return "Could not undo this reminder.";
                        AlarmMode.select(MainActivity.this,id,false);AlertEngine.clear(MainActivity.this,id);lastAssistantSave="";
                    }
                    case "saveVoiceBatch", "saveManualBatch" -> {return saveReminderBatch(data,store,action.equals("saveVoiceBatch"));}
                    case "undoVoiceBatch" -> {
                        if(!voiceSessionCurrent(data.optString("lease"))||!VoiceRecoveryRules.sameOwner(voiceBatchUndoOwner,currentVoiceOwner()))return "Account changed. Nothing undone.";
                        if(!store.deleteVoiceBatch(voiceBatchUndoOwner,voiceBatchUndo,()->voiceSessionCurrent(data.optString("lease"))))return "Those reminders have changed. Manage them in Tasks.";
                        for(long id:voiceBatchUndo){AlarmMode.select(MainActivity.this,id,false);AlertEngine.clear(MainActivity.this,id);}
                        voiceBatchUndo=java.util.Collections.emptyList();
                    }
                    case "save" -> {
                        if(data.has("ws08ExpectedRevision")){
                            if(r==null||!r.eventType.isEmpty()||r.state().equals("done")||auth==null||!auth.utilityOwner().equals(data.optString("ws08ExpectedOwner"))||data.optString("ws08ExpectedOwner").isEmpty()||r.rev()!=data.optInt("ws08ExpectedRevision",-1)||!r.state().equals(data.optString("ws08ExpectedState")))return "This reminder or account changed. Reopen the suggestion.";
                            // The existing store.edit compare-and-set also rejects a changed row after this check.
                        }
                        String title=data.optString("title").trim();
                        if(title.isEmpty()||title.length()>120)return "Enter a name of up to 120 characters.";
                        boolean event=data.optBoolean("event",false);
                        String notes=data.optString("notes",r==null?"":r.notes).trim();
                        if(notes.length()>1000)return "Notes can contain up to 1,000 characters.";
                        String cat=event?"Personal":oneOf(data.optString("category"),"Personal","Work","Health","Study","Bills","Other");
                        String kind=event?oneOf(data.optString("type"),"Birthday","Anniversary","Other"):"";
                        String repeat=event?oneOf(data.optString("repeat","yearly"),"yearly","none"):oneOf(data.optString("repeat"),"none","daily","weekly","monthly","yearly");
                        repeat=repeat.equals("none")?"Once":Character.toUpperCase(repeat.charAt(0))+repeat.substring(1);
                        String priority=event?"Normal":oneOf(data.optString("priority"),"medium","low","high","urgent");
                        priority=priority.equals("medium")?"Normal":Character.toUpperCase(priority.charAt(0))+priority.substring(1);
                        ZoneId zone=ZoneId.systemDefault();
                        LocalDate day=LocalDate.parse(data.getString("date"));
                        LocalTime time=LocalTime.parse(data.getString("time"));
                        LocalDateTime local=day.atTime(time);
                        boolean preserveEventZone=event&&r!=null&&!r.eventType.isEmpty()&&PlanRules.sameWallTime(r.anchor,r.zone,local);
                        if(preserveEventZone)zone=ZoneId.of(r.zone);
                        List<ZoneOffset> offsets=zone.getRules().getValidOffsets(local);
                        if(offsets.size()!=1)return "This time is skipped or repeated when the clock changes. Choose another time.";
                        long when=local.atOffset(offsets.get(0)).toInstant().toEpochMilli();
                        long now=System.currentTimeMillis();
                        // Renaming a recurring task must not move its recurrence anchor.
                        // E.g. a 31 Jan monthly series is still a 31st series after editing in February.
                        boolean keepTaskAnchor=!event&&r!=null&&!r.state().equals("done")&&
                            !repeat.equals("Once")&&repeat.equals(r.repeat)&&PlanRules.sameWallTime(r.due(),zone.getId(),local);
                        long anchor=keepTaskAnchor||preserveEventZone?r.anchor:when;
                        String recurrenceZone=keepTaskAnchor?r.zone:zone.getId();
                        int advanceDays=event?data.optInt("advanceDays",0):0;
                        if(advanceDays!=0&&advanceDays!=1&&advanceDays!=3&&advanceDays!=7)return "Choose a valid advance notice.";
                        if(event)when=PlanRules.eventAlert(anchor,advanceDays,recurrenceZone,now,repeat.equals("Yearly"));
                        if(when<=now)return "Choose a future date and time.";
                        boolean assistant=data.optBoolean("assistant",false);
                        final String assistantOwner=currentVoiceOwner();
                        if(assistant&&(!voiceSessionCurrent(data.optString("lease"))||!VoiceRecoveryRules.sameOwner(assistantOwner,data.optString("owner"))))return "Account changed. Nothing saved.";
                        if(assistant&&r==null){
                            final String identity=ReminderOrder.key(when,title,cat);
                            for(ReminderStore.Reminder existing:store.all()){
                                if(!existing.state().equals("done")&&identity.equals(ReminderOrder.key(existing.due(),existing.title(),existing.category)))
                                    return "A reminder with the same title, category and time already exists.";
                            }
                        }
                        if(assistant&&(!voiceSessionCurrent(data.optString("lease"))||!VoiceRecoveryRules.sameOwner(assistantOwner,currentVoiceOwner())))return "Account changed. Nothing saved.";
                        boolean useAlarm=!event&&data.optBoolean("alarmMode",true);
                        PersonalAlarmMetadata voiceAlarm=new PersonalAlarmMetadata(useAlarm,useAlarm&&"voice".equals(data.optString("alarmVoice")),useAlarm&&data.optBoolean("alarmSpokenType",false),data.optBoolean("alarmFullScreenPreference",true),0,0);
                        long id;
                        if(data.has("ws08ExpectedRevision")&&(auth==null||!auth.utilityOwner().equals(data.optString("ws08ExpectedOwner"))))return "Account changed. Reopen the suggestion.";
                        if(r==null)id=assistant?store.addAssistantReminder(assistantOwner,title,when,anchor,repeat,recurrenceZone,priority,cat,kind,advanceDays,notes,voiceAlarm,()->voiceSessionCurrent(data.optString("lease"))):store.add(title,when,anchor,repeat,recurrenceZone,priority,cat,kind,advanceDays,notes);
                        else {
                            if(data.has("ws08ExpectedRevision")){
                                if(!store.rescheduleVerified(r,data.optString("ws08ExpectedOwner"),data.optString("ws08ExpectedBinding"),data.optString("ws08ScheduleVersion"),title,when,anchor,repeat,recurrenceZone,priority,cat,kind,advanceDays,notes))return "Your reminder, schedule or account changed. Reopen the suggestion.";
                            }else if(!store.edit(r,title,when,anchor,repeat,recurrenceZone,priority,cat,kind,advanceDays,notes))return "This reminder changed. Reopen it and try again.";
                            id=r.id();AlertEngine.clear(MainActivity.this,id);
                        }
                        if(assistant&&(!voiceSessionCurrent(data.optString("lease"))||!VoiceRecoveryRules.sameOwner(assistantOwner,currentVoiceOwner())))return "Account changed. Check Tasks in the original account before retrying.";
                        if(!assistant&&!event&&(r==null||data.has("alarmMode")||data.has("alarmFullScreenPreference"))){
                            if(!store.updateAlarm(id,a->{
                                boolean alarm=data.optBoolean("alarmMode",r==null||a.alarm());
                                return new PersonalAlarmMetadata(alarm,alarm&&(data.has("alarmVoice")?"voice".equals(data.optString("alarmVoice")):a.voice()),alarm&&data.optBoolean("alarmSpokenType",a.spokenType()),data.optBoolean("alarmFullScreenPreference",a.fullScreen()),alarm?a.followupAt():0,a.snoozedUntil());
                            }))return "Reminder saved, but alarm preferences could not be verified. Reopen Tasks.";
                        }
                        scheduleSaved(store,java.util.List.of(id));
                        if(assistant&&r==null){lastAssistantSave=Long.toString(id);lastAssistantOwner=assistantOwner;}
                        confirmedFeedback(assistant);
                    }
                    case "delete" -> {
                        if(r==null||!store.delete(r))return "This reminder changed. Try again.";
                        AlarmMode.select(MainActivity.this,r.id(),false);
                        AlertEngine.clear(MainActivity.this,r.id());
                    }
                    case "done" -> {
                        if(r==null||r.state().equals("done"))return "This reminder changed. Try again.";
                        long completedAt=System.currentTimeMillis();
                        long next="Once".equals(r.repeat)?r.due():AlertEngine.nextAfter(r,Math.max(r.due(),completedAt));
                        if(!store.completeExplicit(r,data.optString("ws08ExpectedBinding"),next,completedAt))return "This reminder or account changed. Try again.";
                        AlertEngine.clear(MainActivity.this,r.id());if(!"Once".equals(r.repeat))AlertEngine.schedule(MainActivity.this,store.get(r.id()));
                        ReminderStore.Reminder current=store.get(r.id());
                        if(current!=null){if(swipeUndo.size()>=100)swipeUndo.remove(swipeUndo.keySet().iterator().next());swipeUndo.put(r.id(),new ReminderStore.Reminder[]{r,current});}
                        confirmedFeedback(false);
                    }
                    case "undoDone" -> {
                        ReminderStore.Reminder[] record=r==null?null:swipeUndo.get(r.id());
                        if(record==null||r.rev()!=record[1].rev()||!r.state().equals(record[1].state()))return "This reminder changed since completion.";
                        if(!store.undoExplicitCompletion(record[0],r,data.optString("ws08ExpectedBinding")))return "Could not undo this completion.";
                        swipeUndo.remove(r.id());AlertEngine.clear(MainActivity.this,r.id());AlertEngine.reconcile(MainActivity.this,store);
                    }
                    case "profileDetails" -> {
                        String name=data.optString("name").replaceAll("[\\p{Cntrl}]","").trim();
                        String phone=data.optString("phone").trim();
                        String country=data.optString("country").toUpperCase(Locale.ROOT);
                        int digits=phone.replaceAll("[^0-9]","").length();
                        if(name.length()>60)return "Enter a shorter name.";
                        if(!phone.isEmpty()&&(!phone.matches("[+]?[0-9 ()-]{6,29}")||digits<6||digits>15))return "Enter a valid phone number, or leave it blank.";
                        if(!country.isEmpty()&&!java.util.Arrays.asList(Locale.getISOCountries()).contains(country))return "Choose a valid country.";
                        if(auth.status().optBoolean("signedIn",false)&&!phone.isEmpty()&&!phone.replaceAll("[ ()-]","").matches("^\\+[1-9][0-9]{6,14}$"))return "Include the country code, such as +91, or leave your phone blank.";
                        try{if(!auth.saveProfileDetails(new JSONObject().put("name",name).put("phone",phone).put("country",country),data.optString("profileBinding")))return "Could not save your profile.";}
                        catch(Exception ignored){return "Could not save your profile.";}
                        refreshCloudProfile();
                    }
                    case "settings" -> {
                        JSONObject settings=new JSONObject().put("language",lang(data.optString("language"))).put("input",lang(data.optString("input")))
                            .put("inputAuto",data.optBoolean("inputAuto",true)).put("welcomeSeen",data.optBoolean("welcomeSeen",false)).put("voice",data.optBoolean("voice",true)).put("soundEffects",data.optBoolean("soundEffects",false)).put("setupLanguageSeen",data.optBoolean("setupLanguageSeen",false)).put("uiLocale",oneOf(data.optString("uiLocale","auto"),"auto","en","hi","ru","es","pt","fr","de","ar","id","zh","ja")).put("theme","dark".equals(data.optString("theme"))?"dark":"light").put("dark",data.optBoolean("dark")).put("privacy",data.optBoolean("privacy"))
                            .put("rate",Math.max(0.75,Math.min(1.25,data.optDouble("rate",0.95))))
                            .put("voiceName",data.optString("voiceName","").substring(0,Math.min(180,data.optString("voiceName","").length())))
                            .put("style",oneOf(data.optString("style","Auto"),"Auto","Male","Female"))
                            .put("liveReminderAudio",data.optBoolean("liveReminderAudio",false));
                        String profileName=data.optString("profileName","").replaceAll("[\\p{Cntrl}]","").trim();
                        JSONArray seen=new JSONArray(); JSONArray incoming=data.optJSONArray("seenAlerts");
                        if(incoming!=null)for(int i=Math.max(0,incoming.length()-100);i<incoming.length();i++){
                            String item=incoming.optString(i,"");
                            if(item.matches("[0-9]+[|][0-9]{4}-[0-9]{2}-[0-9]{2}[|][0-9]{2}:[0-9]{2}[|](notified|missed)"))seen.put(item);
                        }
                        String country=data.optString("profileCountry","").toUpperCase(Locale.ROOT);
                        if(!java.util.Arrays.asList(Locale.getISOCountries()).contains(country)) country="";
                        // Old shared profile fields are quarantined; account details use AuthGateway.
                        settings.put("onlineReminderHelp",data.optBoolean("onlineReminderHelp",false));
                        if(!auth.localActionCurrent(owner,binding)||!getPreferences(0).edit().putString("ui_settings",settings.toString()).putString(scopedPreference("seen-alerts",owner),seen.toString()).commit())return "Could not save settings.";
                        if(!settings.optBoolean("liveReminderAudio",false))runOnUiThread(()->{
                            if("reminder".equals(activeLiveKind)&&!liveReminderAudioAllowed()){endLive();liveMessage("error","","Online reminder audio is off. Device voice is available.");}
                        });
                        com.pingmee.app.feature.widget.WidgetLifecycle.setPrivacy(MainActivity.this,settings.optBoolean("privacy",false));
                        if(settings.optBoolean("soundEffects",false))runOnUiThread(()->{if(!closed&&uiFeedback!=null)uiFeedback.prepare();});
                    }
                    default -> {return "Unsupported action.";}
                }
                if(!auth.localActionCurrent(owner,binding))return "Account changed. Check the original account before retrying.";
                if(!"settings".equals(action))runOnUiThread(()->refreshPersonalSync());
                return "";
            }catch(DateTimeException e){return "Enter a valid date and time.";}
            catch(IllegalArgumentException e){return "Choose valid reminder values.";}
            catch(JSONException|RuntimeException e){return "Could not save the change. Try again.";}
        }
        @JavascriptInterface public String plan(String phrase){
            if(phrase==null||phrase.length()>2000)return "{\"kind\":\"message\",\"question\":\"Use up to 2,000 characters.\"}";
            try{
                SmartPlanner.Result r=SmartPlanner.analyse(phrase,ZonedDateTime.now());
                JSONArray times=new JSONArray(),steps=new JSONArray();
                for(LocalTime t:r.choices)times.put(t.toString());
                for(String step:r.steps)steps.put(step);
                return new JSONObject().put("kind",r.kind).put("title",r.title).put("question",r.question)
                    .put("date",r.day==null?"":r.day.toString()).put("time",r.time==null?"":r.time.toString())
                    .put("choices",times).put("steps",steps).put("direct",r.direct).toString();
            }catch(RuntimeException|JSONException e){return "{\"kind\":\"message\",\"question\":\"Could not interpret that instruction. Try the manual form.\"}";}
        }
        @JavascriptInterface public String draft(String text){
            if(text==null||text.length()>2000)return "{}";
            try {
                ZonedDateTime now=ZonedDateTime.now();
                VoiceDraft draft=VoiceDraft.parse(text,now);
                JSONObject out=new JSONObject().put("title",draft.title.substring(0,Math.min(120,draft.title.length())));
                if(draft.due>0){
                    LocalDateTime date=Instant.ofEpochMilli(draft.due).atZone(now.getZone()).toLocalDateTime();
                    if(date.getSecond()!=0||date.getNano()!=0)date=date.plusMinutes(1).truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
                    out.put("date",date.toLocalDate().toString()).put("time",date.toLocalTime().truncatedTo(java.time.temporal.ChronoUnit.MINUTES).toString());
                }
                return out.toString();
            } catch(RuntimeException|JSONException e){return "{}";}
        }
        @JavascriptInterface public void voices(String language){
            runOnUiThread(()->{
                JSONArray items=new JSONArray();
                try{
                    String locale=Locale.forLanguageTag(lang(language)).getLanguage();
                    if(speakReady&&tts.getVoices()!=null)for(android.speech.tts.Voice v:tts.getVoices())
                        if(!v.isNetworkConnectionRequired()&&v.getLocale().getLanguage().equals(locale)&&(v.getFeatures()==null||!v.getFeatures().contains(android.speech.tts.TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)))items.put(v.getName());
                }catch(RuntimeException ignored){}
                js("window.nativeVoiceList?.("+JSONObject.quote(language)+","+items.toString()+")");
            });
        }
        private void aiResult(int tag,JSONObject data,String error){
            runOnUiThread(()->{
                if(closed)return;
                js("window.nativeAiResult?.("+tag+","+(data==null?"null":data.toString())+","+(error==null?"null":JSONObject.quote(error))+")");
            });
        }
        @JavascriptInterface public void screen(boolean dark){runOnUiThread(()->{
            if(closed)return;
            int bg=dark?0xff393145:0xfffcf9fd;
            getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
            if(Build.VERSION.SDK_INT>=30){
                android.view.WindowInsetsController bars=web.getWindowInsetsController();
                int mask=android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                if(bars!=null)bars.setSystemBarsAppearance(dark?0:mask,mask);
                if(web.getParent() instanceof android.widget.FrameLayout) ((android.widget.FrameLayout)web.getParent()).setBackgroundColor(bg);
            }else getWindow().getDecorView().setSystemUiVisibility(dark?0:android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
            web.setBackgroundColor(bg);
        });}
        @JavascriptInterface public boolean supportsVoiceSession(){return true;}
        @JavascriptInterface public void open(String action,String language){dispatchOpen(action,language,"");}
        @JavascriptInterface public void openBound(String action,String language,String binding){dispatchOpen(action,language,binding);}
        private void dispatchOpen(String action,String language,String binding){if(auth==null||action==null)return;final String owner=auth.utilityOwner();runOnUiThread(()->{
            if(closed)return;
            if(java.util.Set.of("batch","voice","voice-session","voice-finish","alert-channel").contains(action)&&!auth.localActionCurrent(owner,binding))return;
            switch(action){
                case "notifications" -> askNotifications();
                case "notifications-first" -> askFirstNotifications();
                case "alarms" -> alarmSettings();
                case "alert-channel" -> alertChannelSettings(language);
                case "alarm-voice-preview" -> {stopAlarmVoicePreview();alarmVoicePreview=AlarmVoice.preview(MainActivity.this);}
                case "alarm-voice-stop" -> stopAlarmVoicePreview();
                case "alarm-full-screen" -> fullScreenAlarmSettings();
                case "alarm-diagnostics" -> {if(foreground&&!isFinishing())AlertDiagnostics.show(MainActivity.this);}
                case "voice-session" -> {try{boolean auto=language!=null&&language.startsWith("auto:");beginVoiceSession(Locale.forLanguageTag(lang(auto?language.substring(5):language)),auto);}catch(IllegalArgumentException ignored){failVoiceSession("Voice language unavailable.");}}
                case "voice" -> {clearVoiceSession();try{boolean auto=language!=null&&language.startsWith("auto:");startVoice(Locale.forLanguageTag(lang(auto?language.substring(5):language)),auto);}catch(IllegalArgumentException ignored){voiceStatus("Voice language unavailable","language");}}
                case "voice-stop" -> {pendingVoice=null;pendingVoiceAuto=false;pendingVoiceSession=false;voicePermissionReady=false;clearVoiceSession();stopVoice();}
                case "voice-finish" -> {
                    if(sessionLocale!=null){finishVoiceSession();return;}
                    if(recognizer!=null)try{recognizer.stopListening();}
                    catch(RuntimeException ex){stopVoice();voiceStatus("Could not finish listening.");}
                }
                case "speech-stop" -> {replyDone(replyTurn,false);if(tts!=null)tts.stop();}
                case "batch" -> batchPlan(owner,binding);
                case "exit" -> finish();
                default -> {}
            }
        });}
        @JavascriptInterface public void speak(String phrase,String language){final String owner=currentVoiceOwner(),lease=voiceSessionKey();runOnUiThread(()->{if(voiceSessionCurrent(lease)&&VoiceRecoveryRules.sameOwner(owner,currentVoiceOwner()))speakPhrase(phrase,language,0);});}
        @JavascriptInterface public void speakBriefing(String phrase,String language,String owner,String lease){
            if(!voiceSessionCurrent(lease))return;
            if(!VoiceRecoveryRules.sameOwner(owner,currentVoiceOwner()))return;
            final String binding=voiceBinding();
            runOnUiThread(()->{if(voiceSessionCurrent(lease)&&voiceBindingCurrent(binding)&&VoiceRecoveryRules.sameOwner(owner,currentVoiceOwner()))speakPhrase(phrase,language,0);});
        }
        @JavascriptInterface public void speakAssistant(String phrase,String language){final String owner=currentVoiceOwner(),lease=voiceSessionKey();runOnUiThread(()->{if(voiceSessionCurrent(lease)&&VoiceRecoveryRules.sameOwner(owner,currentVoiceOwner()))speakPhrase(phrase,language,0,true);});}
        @JavascriptInterface public void speakTurn(int id,String phrase,String language){
            final String owner=currentVoiceOwner(),lease=voiceSessionKey();runOnUiThread(()->{if(id>0&&voiceSessionCurrent(lease)&&VoiceRecoveryRules.sameOwner(owner,currentVoiceOwner()))speakPhrase(phrase,language,id);});
        }
    }
    private void speakPhrase(String phrase,String language,int turn){speakPhrase(phrase,language,turn,turn>0);}
    private void speakPhrase(String phrase,String language,int turn,boolean assistantReply){
        replyDone(replyTurn,false);
        if(closed)return;
        replyTurn=turn;
        if(!foreground||phrase==null||phrase.isBlank()||phrase.length()>4000){replyDone(turn,false);return;}
        try{
            JSONObject prefs=new JSONObject(getPreferences(0).getString("ui_settings","{}"));
            if(!speakReady||tts.getVoices()==null){if(turn==0)toast("No device voice is ready.");replyDone(turn,true);return;}
            Locale loc=Locale.forLanguageTag(lang(language));
            if(!SoftSpeech.selectVoice(tts,loc,prefs.optString("voiceName",""),prefs.optString("style","Auto"))){
                if(turn==0)toast("Install an offline text-to-speech voice in Android Settings.");
                replyDone(turn,true);return;
            }
            android.os.Bundle params=SoftSpeech.configure(tts,prefs.optDouble("rate",0.95),assistantReply);
            if(tts.speak(phrase,android.speech.tts.TextToSpeech.QUEUE_FLUSH,params,turn>0?"ping-turn-"+turn:"ping-ui")
                !=android.speech.tts.TextToSpeech.SUCCESS){replyDone(turn,true);return;}
            if(turn>0)replyHandler.postDelayed(()->{if(replyTurn==turn){replyDone(turn,true);tts.stop();}},12000);
        }catch(RuntimeException|JSONException ignored){replyDone(turn,true);}

    }
    private void alertChannelSettings(String id){
        try(ReminderStore store=new ReminderStore(this)){
            ReminderStore.Reminder r=store.get(Long.parseLong(id));
            if(r!=null){
                String channel;
                if(AlarmMode.applies(this,r))channel=AlarmMode.channelId(this,r);
                else{AlertEngine.channel(this);channel=AlertEngine.CHANNEL;}
                startActivity(new Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName())
                    .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID,channel));
                return;
            }
        }catch(RuntimeException ignored){}
        askNotifications();
    }
    private void askFirstNotifications(){
        // Never auto-open Settings or repeat a denied prompt.
        if(!foreground||Build.VERSION.SDK_INT<33
            ||checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==android.content.pm.PackageManager.PERMISSION_GRANTED
            ||getPreferences(0).getBoolean("asked_notifications",false))return;
        askNotifications();
    }

    private void askNotifications(){
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED
            && (!getPreferences(0).getBoolean("asked_notifications",false)||shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))){
            getPreferences(0).edit().putBoolean("asked_notifications",true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},1);
        }else startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));
    }
    @Override public void onRequestPermissionsResult(int request,String[] names,int[] results){
        super.onRequestPermissionsResult(request,names,results);
        if(request==45){
            String[] args=pendingLive;pendingLive=null;
            if(args!=null){
                if(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)
                    liveMessage("done","","Microphone allowed. Tap Start to begin streaming.");
                else liveMessage("error","","Microphone permission was not granted.");
            }
            return;
        }
        if(request==44){
            if(pendingVoice!=null){
                if(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED){
                    voicePermissionReady=true;resumeGrantedVoice();
                }else{
                    pendingVoice=null;pendingVoiceAuto=false;pendingVoiceSession=false;voicePermissionReady=false;
                    clearVoiceSession();voiceStatus("Microphone permission is off.");
                }
            }
            return;
        }
        AlertEngine.reconcile(this,db);render();
    }
    private void fullScreenAlarmSettings(){
        if(Build.VERSION.SDK_INT<34)return;
        try{startActivity(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,Uri.parse("package:"+getPackageName())));}
        catch(ActivityNotFoundException|SecurityException e){toast("Full-screen alerts are unavailable on this phone.");}
    }
    private void alarmSettings(){
        if(Build.VERSION.SDK_INT>=31){
            try{startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())));}
            catch(ActivityNotFoundException e){Toast.makeText(this,"Open Android Settings → Alarms & reminders.",Toast.LENGTH_LONG).show();}
        }
    }
    private void batchPlan(String planOwner,String planBinding){
        if(!auth.localActionCurrent(planOwner,planBinding))return;
        EditText e=new EditText(this);e.setMinLines(5);e.setGravity(android.view.Gravity.TOP);
        e.setHint("yyyy-MM-dd HH:mm | Reminder title");
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(3000)});
        LinearLayout f=column();pad(f,16,5);
        add(f,txt(NativeCopy.text(this,"Enter one task per line, for the next 7 calendar days. Review before saving."),14,MUTED,false),0);
        add(f,e,4);
        AlertDialog d=new AlertDialog.Builder(this).setTitle(NativeCopy.text(this,"Plan a week")).setView(wrapForm(f))
            .setNegativeButton(NativeCopy.text(this,"Cancel"),null).setPositiveButton(NativeCopy.text(this,"Review"),null).create();
        d.setOnShowListener(ignore->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!auth.localActionCurrent(planOwner,planBinding)){d.dismiss();return;}
            java.time.ZoneId z=java.time.ZoneId.systemDefault();
            java.time.LocalDate today=java.time.LocalDate.now(z);
            java.time.format.DateTimeFormatter fmt=java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm",java.util.Locale.ROOT)
                .withResolverStyle(java.time.format.ResolverStyle.STRICT);
            java.util.ArrayList<String> titles=new java.util.ArrayList<>();
            java.util.ArrayList<Long> times=new java.util.ArrayList<>();java.util.HashSet<String> seen=new java.util.HashSet<>();
            try(ReminderStore bound=new ReminderStore(this,planOwner,planBinding)){for(ReminderStore.Reminder existing:bound.all())
                if(!existing.state().equals("done"))seen.add(existing.due()+"|"+existing.title().toLowerCase(java.util.Locale.ROOT));}
            StringBuilder preview=new StringBuilder();int line=0;
            for(String raw:e.getText().toString().split("\n")){
                line++;if(raw.trim().isEmpty())continue;
                String[] sp=raw.split("\\|",2);
                try{
                    if(sp.length!=2)throw new IllegalArgumentException();
                    String name=sp[1].trim();java.time.LocalDateTime due=java.time.LocalDateTime.parse(sp[0].trim(),fmt);
                    java.util.List<java.time.ZoneOffset> offsets=z.getRules().getValidOffsets(due);
                    if(offsets.size()!=1)throw new IllegalArgumentException();
                    long at=due.atOffset(offsets.get(0)).toInstant().toEpochMilli();
                    if(name.isEmpty()||name.length()>120||!due.toLocalDate().isBefore(today.plusDays(7))||at<=System.currentTimeMillis())throw new IllegalArgumentException();
                    if(!seen.add(at+"|"+name.toLowerCase(java.util.Locale.ROOT))){e.setError("Duplicate on line "+line);return;}
                    if(titles.size()==20){e.setError("Up to 20 reminders per batch");return;}
                    titles.add(name);times.add(at);preview.append(date(at)).append(" · ").append(name).append("\n");
                }catch(java.time.DateTimeException|IllegalArgumentException x){e.setError("Check date, time and title on line "+line);return;}
            }
            if(titles.isEmpty()){e.setError("Enter at least one reminder");return;}
            new AlertDialog.Builder(this).setTitle("Review "+titles.size()+" reminders").setMessage(preview.toString())
                .setNegativeButton(NativeCopy.text(this,"Back"),null).setPositiveButton(NativeCopy.text(this,"Save all"),(a,w)->{
                    long now=System.currentTimeMillis();
                    if(times.stream().anyMatch(t->t<=now)){e.setError("A time has passed; update and review again.");return;}
                    if(!auth.localActionCurrent(planOwner,planBinding)){d.dismiss();return;}
                    try(ReminderStore bound=new ReminderStore(this,planOwner,planBinding)){
                        java.util.List<Long> ids=bound.addBatch(titles,times,z.getId());
                        if(!auth.localActionCurrent(planOwner,planBinding)){d.dismiss();return;}scheduleSaved(bound,ids);
                    }catch(JSONException|RuntimeException ex){e.setError("Could not save. Check the original account before retrying.");return;}
                    d.dismiss();render();
                    boolean failed=false, delayed=false;
                    for(int i=0;i<lastSavedAlerts.length();i++){
                        JSONObject result=lastSavedAlerts.optJSONObject(i);
                        String status=result==null?"failed":result.optString("status","failed");
                        failed|="failed".equals(status)||"blocked".equals(status);
                        delayed|="inexact".equals(status);
                    }
                    if(!AlertEngine.allowed(this)){
                        Toast.makeText(this,NativeCopy.text(this,"Saved. Turn on notifications for alerts."),Toast.LENGTH_LONG).show();
                        askFirstNotifications();
                    }else if(failed){
                        Toast.makeText(this,AlertDiagnostics.copy(this,"Saved. Some alerts could not be scheduled.","सेव हुआ। कुछ अलर्ट तय नहीं हो सके।","Сохранено. Часть уведомлений не запланирована."),Toast.LENGTH_LONG).show();
                    }else if(delayed){
                        Toast.makeText(this,NativeCopy.text(this,"Alerts may arrive late"),Toast.LENGTH_LONG).show();
                    }
                }).show();
        }));d.show();
    }
    private void voiceStatus(String status){voiceStatus(status,"idle");}
    private void voiceStatus(String status,String phase){js("window.plannerVoiceStatus?.("+JSONObject.quote(status)+","+JSONObject.quote(phase)+")");}
    private static String transcript(Bundle data){
        if(data==null)return "";
        ArrayList<String> values=data.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
        if(values==null||values.isEmpty()||values.get(0)==null)return "";
        String s=values.get(0).trim();return s.substring(0,Math.min(s.length(),2000));
    }
    // Capture one user-initiated speaking session; retain only recognized text in RAM.
    static final long SESSION_QUIET_MS=3600;
    private final android.os.Handler voiceSessionHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.ArrayList<String> voiceChunks=new java.util.ArrayList<>();
    private Locale sessionLocale;
    private boolean sessionAuto,sessionFinalizing,sessionHeard,sessionReady;
    private String sessionTag="",sessionOwner="",sessionLease="",pendingCaptureOwner="",pendingCaptureLease="";
    private boolean sessionDetected;
    private SpeechLocaleRules.Selection sessionSelection;
    private final Runnable quietSession=this::finishVoiceSession;
    private final Runnable restartSession=()->{if(sessionLocale!=null&&foreground&&!sessionFinalizing&&recognizer==null)startVoice(sessionLocale,sessionAuto);};
    private final Runnable timeoutSession=()->{if(sessionLocale!=null)failVoiceSession("Listening stopped. Try fewer reminders at a time.");};
    private final Runnable timedOutFinal=()->{if(sessionLocale!=null&&sessionFinalizing){if(sessionHeard)failVoiceSession("I missed the end. Please try again.");else deliverVoiceSession();}};
    private void clearVoiceSession(){
        voiceSessionHandler.removeCallbacks(quietSession);voiceSessionHandler.removeCallbacks(restartSession);
        voiceSessionHandler.removeCallbacks(timeoutSession);voiceSessionHandler.removeCallbacks(timedOutFinal);
        sessionLocale=null;sessionSelection=null;sessionFinalizing=false;sessionHeard=false;sessionReady=false;voiceChunks.clear();sessionTag="";sessionOwner="";sessionLease="";sessionDetected=false;
    }
    private void failVoiceSession(String text){clearVoiceSession();stopVoice();voiceStatus(text);}
    private void beginVoiceSession(Locale loc,boolean auto){
        clearVoiceSession();sessionOwner=currentVoiceOwner();sessionLease=voiceSessionKey();
        if(sessionOwner.isEmpty()||sessionLease.isEmpty()){voiceStatus("Sign in again or type your reminder.");return;}
        sessionLocale=loc;sessionAuto=auto;
        voiceSessionHandler.postDelayed(timeoutSession,120_000L);startVoice(loc,auto);
    }
    private void sessionQuiet(){
        voiceSessionHandler.removeCallbacks(quietSession);
        voiceSessionHandler.postDelayed(quietSession,SESSION_QUIET_MS);
    }
    private void finishVoiceSession(){
        if(sessionLocale==null||sessionFinalizing)return;
        sessionFinalizing=true;voiceSessionHandler.removeCallbacks(restartSession);
        voiceStatus("Checking request…","processing");
        if(recognizer!=null&&sessionHeard){
            voiceSessionHandler.postDelayed(timedOutFinal,1600);
            try{recognizer.stopListening();}catch(RuntimeException ignored){failVoiceSession("I missed the end. Please try again.");}
        }else deliverVoiceSession();
    }
    private void collectVoiceText(String value,String tag,boolean detected){
        if(sessionLocale==null)return;
        if(!value.isBlank()){
            if(voiceChunks.size()>=30||voiceChunks.stream().mapToInt(String::length).sum()+value.length()>3500){
                failVoiceSession("Listening stopped. Try fewer reminders at a time.");return;
            }
            voiceChunks.add(value);
            if(sessionTag.isEmpty()||detected){sessionTag=tag;sessionDetected=detected;}
        }
        sessionHeard=false;
        if(sessionFinalizing){deliverVoiceSession();return;}
        if(!voiceSessionHandler.hasCallbacks(quietSession))sessionQuiet();
        if(!voiceChunks.isEmpty()){
            js("window.plannerVoiceSessionPartial?.("+JSONObject.quote(String.join(" ",voiceChunks))+")");
            voiceSessionHandler.removeCallbacks(restartSession);voiceSessionHandler.postDelayed(restartSession,100);
        }
    }
    private void deliverVoiceSession(){
        if(sessionLocale==null)return;
        String result=String.join("\n",voiceChunks),tag=sessionTag.isEmpty()?sessionLocale.toLanguageTag():sessionTag;
        boolean detected=sessionDetected;String owner=sessionOwner,lease=sessionLease;
        clearVoiceSession();stopVoice();
        if(!voiceSessionCurrent(lease)||!VoiceRecoveryRules.sameOwner(owner,currentVoiceOwner())){voiceStatus("Account changed. Nothing saved.");return;}
        if(result.isBlank())voiceStatus("Didn’t hear anything.");
        else if(foreground&&!closed)js("window.plannerVoiceSessionResult?.("+JSONObject.quote(result)+","+JSONObject.quote(tag)+","+detected+")");
    }
    private java.util.List<Long> voiceBatchUndo=java.util.Collections.emptyList();
    private String voiceBatchUndoOwner="";
    private String lastVoiceContextOwner="",lastVoiceContextBinding="";
    private String voiceBinding(){return auth==null?"":auth.sessionBinding();}
    private boolean voiceBindingCurrent(String expected){return expected!=null&&expected.equals(voiceBinding());}
    private String voiceSessionKey(){String binding=voiceBinding(),owner=currentVoiceOwner();return owner.isEmpty()||!binding.equals(voiceBinding())?"":owner+"|"+binding;}
    private boolean voiceSessionCurrent(String expected){return VoiceRecoveryRules.sameOwner(expected,voiceSessionKey());}
    private void invalidateVoiceContextIfChanged(){invalidateVoiceContextIfChanged(false);}
    private void invalidateVoiceContextIfChanged(boolean force){
        String owner=currentVoiceOwner(),binding=voiceBinding();if(!force&&owner.equals(lastVoiceContextOwner)&&binding.equals(lastVoiceContextBinding))return;
        lastVoiceContextOwner=owner;lastVoiceContextBinding=binding;voiceContextEpoch.incrementAndGet();endLive();clearVoiceSession();stopVoice();
        pendingVoice=null;voicePermissionReady=false;replyDone(replyTurn,false);if(tts!=null)tts.stop();
        voiceBatchUndo=java.util.Collections.emptyList();voiceBatchUndoOwner="";lastAssistantSave="";lastAssistantOwner="";swipeUndo.clear();lastSavedAlerts=new JSONArray();lastSavedAlertsBinding="";alertTarget.set(0L);
    }
    private String currentVoiceOwner(){
        if(auth==null)return "";
        synchronized(auth){return VoiceRecoveryRules.scopedLocalOwner(auth.status().optBoolean("signedIn",false),auth.familyOwner(),auth.utilityOwner());}
    }
    private String saveReminderBatch(JSONObject data,ReminderStore store,boolean byVoice)throws JSONException {
        String owner=currentVoiceOwner();
        if(byVoice&&(!voiceSessionCurrent(data.optString("lease"))||!VoiceRecoveryRules.sameOwner(owner,data.optString("owner"))))return "Account changed. Nothing saved.";
        JSONArray rows=data.optJSONArray("rows");
        if(rows==null||rows.length()<2||rows.length()>(byVoice?6:20))return byVoice?"Say two to six reminders at a time.":"Add between 2 and 20 reminders.";
        ZoneId zone=ZoneId.systemDefault();long now=System.currentTimeMillis();
        java.util.ArrayList<String> titles=new java.util.ArrayList<>(), notes=new java.util.ArrayList<>(), repeats=new java.util.ArrayList<>(), priorities=new java.util.ArrayList<>(), categories=new java.util.ArrayList<>();
        java.util.ArrayList<Long> times=new java.util.ArrayList<>();
        java.util.ArrayList<Boolean> alarmModes=new java.util.ArrayList<>();
        java.util.ArrayList<PersonalAlarmMetadata> voiceAlarms=new java.util.ArrayList<>();
        java.util.HashSet<String> seen=new java.util.HashSet<>();
        for(ReminderStore.Reminder old:store.all())if(!old.state().equals("done"))seen.add(ReminderOrder.key(old.due(),old.title(),old.category));
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row==null)return "Could not read all reminders.";
            String title=row.optString("title").trim();
            if(title.isBlank()||title.length()>120)return "Check the reminder names.";
            LocalDateTime when=LocalDate.parse(row.getString("date")).atTime(LocalTime.parse(row.getString("time")));
            List<ZoneOffset> offsets=zone.getRules().getValidOffsets(when);
            if(offsets.size()!=1)return "A reminder has an ambiguous clock time. Nothing saved.";
            long due=when.atOffset(offsets.get(0)).toInstant().toEpochMilli();
            if(due<=now)return "A reminder time has passed. Nothing saved.";
            String category=ReminderOrder.category(row.optString("category","Personal"));
            categories.add(category);
            if(!seen.add(ReminderOrder.key(due,title,category)))return "One of these reminders already exists. Nothing saved.";
            String note=row.optString("notes").trim();if(note.length()>1000)return "Notes can contain up to 1,000 characters.";
            titles.add(title);notes.add(note);times.add(due);alarmModes.add(row.optBoolean("alarmMode",true));
            boolean alarm=row.optBoolean("alarmMode",true);voiceAlarms.add(new PersonalAlarmMetadata(alarm,alarm&&"voice".equals(row.optString("alarmVoice")),alarm&&row.optBoolean("alarmSpokenType",false),row.optBoolean("alarmFullScreenPreference",true),0,0));
            repeats.add(VoiceBatchRules.repeat(byVoice?row.optString("repeat"):"none"));
            priorities.add(VoiceBatchRules.priority(byVoice?row.optString("priority"):"medium"));
        }
        if(byVoice&&(!voiceSessionCurrent(data.optString("lease"))||!VoiceRecoveryRules.sameOwner(owner,currentVoiceOwner())))return "Account changed. Nothing saved.";
        java.util.List<Long> saved=store.addVoiceBatch(owner,titles,times,notes,zone.getId(),repeats,priorities,voiceAlarms,categories,()->!byVoice||voiceSessionCurrent(data.optString("lease")));
        if(byVoice&&(!voiceSessionCurrent(data.optString("lease"))||!VoiceRecoveryRules.sameOwner(owner,currentVoiceOwner())))return "Account changed. Check Tasks in the original account before retrying.";
        if(byVoice){voiceBatchUndo=saved;voiceBatchUndoOwner=owner;}
        if(!byVoice)for(int i=0;i<saved.size();i++)if(alarmModes.get(i))AlarmMode.select(this,saved.get(i),true);
        scheduleSaved(store,saved);
        confirmedFeedback(byVoice);
        return "";
    }
    private void stopVoice(){
        if(recognizer!=null){android.speech.SpeechRecognizer active=recognizer;recognizer=null;try{active.cancel();}catch(RuntimeException ignored){}try{active.destroy();}catch(RuntimeException ignored){}}
    }
    @Override protected void onStop(){
        if(recognizer!=null||sessionLocale!=null){clearVoiceSession();stopVoice();voiceStatus("Tap to speak");}
        super.onStop();
    }
    private void resumeGrantedVoice(){
        if(!foreground||!voicePermissionReady||pendingVoice==null)return;
        if(!voiceSessionCurrent(pendingCaptureLease)||!VoiceRecoveryRules.sameOwner(pendingCaptureOwner,currentVoiceOwner())){pendingVoice=null;voicePermissionReady=false;clearVoiceSession();return;}
        Locale loc=pendingVoice;boolean auto=pendingVoiceAuto,batch=pendingVoiceSession;
        pendingVoice=null;pendingVoiceAuto=false;pendingVoiceSession=false;voicePermissionReady=false;
        if(batch)beginVoiceSession(loc,auto);else startVoice(loc,auto);
    }
    private void startVoice(Locale loc,boolean auto){
        if(!foreground){clearVoiceSession();voiceStatus("Tap to speak");return;}
        if(liveVoice!=null||liveRetryPending)endLive();
        final String captureOwner=currentVoiceOwner();
        final String captureBinding=voiceBinding();
        if(captureOwner.isEmpty()||(sessionLocale!=null&&(!voiceSessionCurrent(sessionLease)||!VoiceRecoveryRules.sameOwner(sessionOwner,captureOwner)))){failVoiceSession("Account changed. Nothing saved.");return;}
        if(Build.VERSION.SDK_INT<31||!android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(this)){
            clearVoiceSession();voiceStatus("Offline voice unavailable.");
            return;
        }
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            pendingCaptureOwner=captureOwner;pendingCaptureLease=voiceSessionKey();pendingVoice=loc;pendingVoiceAuto=auto;pendingVoiceSession=sessionLocale!=null;
            voiceStatus("Allow microphone access.","waiting");
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},44);return;
        }
        stopVoice();
        try{
            final android.speech.SpeechRecognizer current=android.speech.SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
            recognizer=current;
            final String[] base={loc.toLanguageTag()};
            final String[] heard={""};
            final boolean[] hasAuto={false};
            final ArrayList<String> allowed=new ArrayList<>();
            final java.util.concurrent.atomic.AtomicBoolean started=new java.util.concurrent.atomic.AtomicBoolean();
            final Intent intent=new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE,base[0])
                .putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
                .putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS,true)
                .putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS,1);
            current.setRecognitionListener(new android.speech.RecognitionListener(){
                private boolean listening=false;
                private long lastLevelAt=0;
                private String partial="";
                public void onReadyForSpeech(Bundle data){if(recognizer==current){if(!listening&&foreground&&uiFeedback!=null&&web!=null&&(sessionLocale==null||!sessionReady))uiFeedback.mic(web);if(sessionLocale!=null)sessionReady=true;listening=true;voiceStatus("Listening…","listening");}}
                public void onBeginningOfSpeech(){if(recognizer!=current)return;
                    if(sessionLocale!=null&&!sessionFinalizing){sessionHeard=true;voiceSessionHandler.removeCallbacks(quietSession);}
                    if(!listening){listening=true;voiceStatus("Listening…","listening");}
                }
                public void onRmsChanged(float rms){
                    if(recognizer!=current||!listening||!Float.isFinite(rms))return;
                    long now=SystemClock.uptimeMillis();
                    if(now-lastLevelAt<90)return;
                    lastLevelAt=now;
                    int level=(int)(100f*Math.max(0f,Math.min((rms+1f)/12f,1f)));
                    js("window.plannerVoiceLevel?.("+level+")");
                }
                public void onBufferReceived(byte[] bytes){}
                public void onEndOfSpeech(){if(recognizer==current){listening=false;if(sessionLocale!=null){if(!sessionFinalizing)sessionQuiet();}else voiceStatus("Checking request…","processing");}}
                public void onError(int error){
                    if(recognizer!=current)return;
                    stopVoice();
                    if(sessionLocale!=null){
                        if(!sessionHeard&&!voiceChunks.isEmpty()&&(error==android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT||error==android.speech.SpeechRecognizer.ERROR_NO_MATCH)){
                            if(sessionFinalizing)deliverVoiceSession();else if(!voiceSessionHandler.hasCallbacks(quietSession))sessionQuiet();
                        }else failVoiceSession(sessionHeard?"I missed part of that. Nothing saved.":"Couldn’t hear you clearly.");
                        return;
                    }
                    if(error==android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT||error==android.speech.SpeechRecognizer.ERROR_NO_MATCH)
                        voiceStatus("Didn’t hear anything.");
                    else if(error==android.speech.SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED||error==android.speech.SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
                        voiceStatus("Voice language unavailable","language");
                    else voiceStatus("Couldn’t start the mic.");
                }
                public void onResults(Bundle data){
                    if(recognizer!=current)return;
                    String value=transcript(data);
                    stopVoice();
                    if(!voiceBindingCurrent(captureBinding)||!VoiceRecoveryRules.sameOwner(captureOwner,currentVoiceOwner())){failVoiceSession("Account changed. Nothing saved.");return;}
                    if(sessionLocale!=null){
                        if(value.isEmpty()&&sessionHeard)failVoiceSession("I missed part of that. Nothing saved.");
                        else collectVoiceText(value,heard[0].isEmpty()?base[0]:heard[0],!heard[0].isEmpty());
                        return;
                    }
                    if(value.isEmpty())voiceStatus("Didn’t hear anything.");
                    else js("window.plannerVoiceResult?.("+JSONObject.quote(value)+","+JSONObject.quote(heard[0].isEmpty()?base[0]:heard[0])+","+(!heard[0].isEmpty())+")");
                }
                public void onPartialResults(Bundle data){
                    if(recognizer!=current||!listening)return;
                    if(!voiceBindingCurrent(captureBinding)||!VoiceRecoveryRules.sameOwner(captureOwner,currentVoiceOwner())){failVoiceSession("Account changed. Nothing saved.");return;}
                    String next=transcript(data);
                    if(!next.isEmpty()&&!partial.equals(next)){
                        partial=next;
                        if(sessionLocale!=null){
                            sessionHeard=true;if(!sessionFinalizing)voiceSessionHandler.removeCallbacks(quietSession);
                            js("window.plannerVoiceSessionPartial?.("+JSONObject.quote(String.join(" ",voiceChunks)+" "+next)+")");
                        }else js("window.plannerVoicePartial?.("+JSONObject.quote(next)+")");
                    }
                }
                public void onLanguageDetection(Bundle data){
                    if(Build.VERSION.SDK_INT<34||recognizer!=current||!hasAuto[0]||data==null)return;
                    int confidence=data.getInt(android.speech.SpeechRecognizer.LANGUAGE_DETECTION_CONFIDENCE_LEVEL,0);
                    if(confidence<android.speech.SpeechRecognizer.LANGUAGE_DETECTION_CONFIDENCE_LEVEL_CONFIDENT)return;
                    String detected=SpeechLocaleRules.tag(data.getString(android.speech.SpeechRecognizer.DETECTED_LANGUAGE));
                    if(detected.isEmpty()||!SpeechLocaleRules.acceptsDetection(new SpeechLocaleRules.Selection(base[0],allowed),detected))return;
                    int switched=data.getInt(android.speech.SpeechRecognizer.LANGUAGE_SWITCH_RESULT,0);
                    if(switched==android.speech.SpeechRecognizer.LANGUAGE_SWITCH_RESULT_SUCCEEDED ||
                       SpeechLocaleRules.language(base[0]).equals(SpeechLocaleRules.language(detected))){
                        heard[0]=detected;
                        js("window.plannerVoiceLanguage?.("+JSONObject.quote(detected)+",\"detected\")");
                    }
                }
                public void onEvent(int code,Bundle data){}
            });
            java.util.function.Consumer<SpeechLocaleRules.Selection> begin=(selection)->{
                if(recognizer!=current||!started.compareAndSet(false,true))return;
                if(sessionLocale!=null)sessionSelection=selection;
                base[0]=selection.base();
                intent.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE,base[0]);
                if(auto&&Build.VERSION.SDK_INT>=34&&selection.canSwitch()){
                    hasAuto[0]=true;allowed.addAll(selection.allowed());
                    intent.putExtra(android.speech.RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION,true)
                        .putExtra(android.speech.RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH,android.speech.RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
                        .putStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES,selection.allowed())
                        .putStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES,selection.allowed());
                }
                String mode=hasAuto[0]?"auto":auto?"fallback":"manual";
                js("window.plannerVoiceLanguage?.("+JSONObject.quote(base[0])+","+JSONObject.quote(mode)+")");
                try{current.startListening(intent);}catch(RuntimeException e){clearVoiceSession();stopVoice();voiceStatus("Couldn’t start the mic.");}
            };
            var fallback=new SpeechLocaleRules.Selection(base[0],new ArrayList<>());
            if(sessionLocale!=null&&sessionSelection!=null)begin.accept(sessionSelection);
            else if(auto&&Build.VERSION.SDK_INT>=33){
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(()->begin.accept(fallback),1800);
                try{current.checkRecognitionSupport(intent,getMainExecutor(),new android.speech.RecognitionSupportCallback(){
                    public void onSupportResult(android.speech.RecognitionSupport support){
                        begin.accept(SpeechLocaleRules.installed(support.getInstalledOnDeviceLanguages(),loc.toLanguageTag(),Locale.getDefault().toLanguageTag()));
                    }
                    public void onError(int error){begin.accept(fallback);}
                });}catch(RuntimeException ignored){begin.accept(fallback);}
            }else begin.accept(fallback);
        }catch(RuntimeException e){clearVoiceSession();stopVoice();voiceStatus("Couldn’t start the mic.");}
    }
}
