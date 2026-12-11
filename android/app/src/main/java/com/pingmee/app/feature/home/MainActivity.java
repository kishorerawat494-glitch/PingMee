package com.pingmee.app.feature.home;
import com.pingmee.app.R;


import com.pingmee.app.feature.profile.ProfilePhoto;
import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.family.alarm.FamilyAlarmReceiver;
import com.pingmee.app.feature.family.alarm.FamilyRefreshJob;
import com.pingmee.app.feature.family.alarm.FamilyPushSettings;
import com.pingmee.app.feature.family.data.FamilyGateway;
import com.pingmee.app.feature.reminder.alarm.AlertEngine;
import com.pingmee.app.feature.reminder.alarm.DueReminderScreen;
import com.pingmee.app.feature.reminder.backup.ReminderBackup;
import com.pingmee.app.feature.reminder.backup.TaskRealtime;
import com.pingmee.app.feature.reminder.data.ReminderStore;
import com.pingmee.app.feature.auth.AccountEvent;
import com.pingmee.app.feature.voice.GeminiSession;
import com.pingmee.app.feature.voice.LiveVoice;
import com.pingmee.app.feature.voice.LiveVoiceState;
import com.pingmee.app.feature.voice.StructuredVoiceActions;
import com.pingmee.app.feature.voice.VoiceRecoveryRules;
import com.pingmee.app.feature.voice.VoicePreferenceRules;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.ViewGroup;
import org.json.JSONObject;
import java.time.ZoneId;

public final class MainActivity extends androidx.appcompat.app.AppCompatActivity {
    private ReminderStore db;
    private final java.util.concurrent.ThreadPoolExecutor alarmRecoveryWorker=new java.util.concurrent.ThreadPoolExecutor(
        1,1,0L,java.util.concurrent.TimeUnit.MILLISECONDS,new java.util.concurrent.ArrayBlockingQueue<>(1),
        new java.util.concurrent.ThreadPoolExecutor.DiscardPolicy());
    private void queueAlarmRecovery(){
        if(closed)return;
        Context app=getApplicationContext();
        alarmRecoveryWorker.execute(()->{
            if(closed)return;
            try(ReminderStore recovery=new ReminderStore(app)){
                AlertEngine.reconcileOnAppResume(app,recovery);
                runOnUiThread(()->{if(!closed&&foreground&&nativeUi!=null)nativeUi.refresh();});
            }catch(RuntimeException failure){
                android.util.Log.w("PingMeeAlerts","Alarm reconciliation deferred: "+failure.getClass().getSimpleName());
            }
        });
    }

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
            ()->runOnUiThread(()->{if(!closed){queueAlarmRecovery();render();}}));
    }
    private android.content.SharedPreferences accountEnvelopePrefs;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener accountEnvelopeListener=(prefs,key)->{
        if(!"account".equals(key)&&!"profile-binding".equals(key))return;
        runOnUiThread(this::onAccountEnvelopeChanged);
    };
    private void onAccountEnvelopeChanged(){
        if(closed)return;
        if(auth!=null&&!photoPickBinding.equals(auth.sessionBinding())){photoPickTag=0;photoPickOwner="";photoPickBinding="";}
        invalidateVoiceContextIfChanged();
        closeDueReminder();
        if(db!=null)queueAlarmRecovery();
        render();
    }
    private com.pingmee.app.ui.NativeRoot.Model nativeUi;
    public AuthGateway nativeAuthGateway(){return auth;}
    public void nativeRefresh(){refreshAuth();refreshCloudProfile();refreshPersonalSync();refreshFamilyAlarms();render();}
    public void nativeGoogleSignIn(){startGoogleAuth();}
    public void nativeAuthAction(String action,String email,String password){changeAuth(action,email,password);}
    public boolean nativeLiveConsent(){return liveReminderAudioAllowed();}
    public String nativeVoiceStyle(){try{return new JSONObject(getPreferences(0).getString("ui_settings","{}")).optString("style","Auto");}catch(Exception e){return "Auto";}}
    public void nativeVoicePreferences(boolean consent,String style){
        try{
            JSONObject p=new JSONObject(getPreferences(0).getString("ui_settings","{}"));
            p.put("liveReminderAudio",consent).put("style",VoicePreferenceRules.style(style));
            if(getPreferences(0).edit().putString("ui_settings",p.toString()).commit()){
                if(!consent){endLive();voiceWarmup.cancel();}else warmSpeakTransport();
                if(nativeUi!=null)nativeUi.preferencesChanged();
            }
        }catch(Exception ignored){}
    }
    public boolean nativeDark(){try{return new JSONObject(getPreferences(0).getString("ui_settings","{}")).optBoolean("dark",false);}catch(Exception e){return false;}}
    public void nativeSetDark(boolean dark){
        try{
            JSONObject p=new JSONObject(getPreferences(0).getString("ui_settings","{}")).put("dark",dark).put("theme",dark?"dark":"light");
            if(getPreferences(0).edit().putString("ui_settings",p.toString()).commit()&&nativeUi!=null)nativeUi.preferencesChanged();
        }catch(Exception ignored){}
    }
    public void nativeReminderNotificationPermission(){askNotifications();}
    public void nativeStartLive(){startLive();}
    public void nativeStopSpeech(){endLive();}
    public void nativeSpeakApproval(java.util.List<StructuredVoiceActions.Saved> saved,String operation,String language,String alarmStatus,int blocked){
        LiveVoice voice=liveVoice;
        if(foreground&&!closed&&voice!=null)voice.announceApproved(saved,operation,language,alarmStatus,blocked);
    }
    public void nativeFamilyPush(boolean enabled){
        if(auth==null||!auth.status().optBoolean("signedIn",false)||!FamilyPushSettings.available(this))return;
        if(enabled){if(FamilyPushSettings.enable(this,auth.familyOwner())){FamilyPushSettings.refresh(this,auth);askFirstNotifications();}}
        else FamilyPushSettings.disable(this,auth);
        if(nativeUi!=null)nativeUi.refresh();
    }

    private volatile boolean closed;
    private AuthGateway auth;

    private volatile boolean authBusy;
    private final java.util.concurrent.ExecutorService authWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private void refreshCloudProfile(){
        if(auth!=null)auth.syncProfile(()->runOnUiThread(()->{if(!closed)render();}));
    }
    private void authMessage(AccountEvent event){authMessage(event,false);}
    private final java.util.concurrent.atomic.AtomicReference<ReminderStore.GuestImportTicket> guestImport=new java.util.concurrent.atomic.AtomicReference<>();
    private void captureGuestImport(){
        if(auth==null||!"guest".equals(auth.liveSpeakOwner()))return;
        try(ReminderStore local=new ReminderStore(this)){
            guestImport.set(local.captureGuestImport());
        }catch(RuntimeException unavailable){guestImport.set(null);}
    }
    private record GuestImportOffer(ReminderStore.GuestImportTicket ticket,String owner,String lease) {}
    private GuestImportOffer pendingGuestImportOffer;
    private void offerGuestImport(ReminderStore.GuestImportTicket ticket){
        if(ticket==null||auth==null||closed||!auth.status().optBoolean("signedIn"))return;
        final String owner=auth.familyOwner(),lease=auth.utilitySessionLeaseV3();
        if(owner.isBlank()||!auth.localActionCurrent(owner,lease))return;
        offerGuestImport(new GuestImportOffer(ticket,owner,lease));
    }
    private void offerGuestImport(GuestImportOffer offer){
        if(offer==null)return;
        final String owner=offer.owner(),lease=offer.lease();
        final ReminderStore.GuestImportTicket ticket=offer.ticket();
        if(closed||auth==null||!auth.localActionCurrent(owner,lease))return;
        if(!foreground){pendingGuestImportOffer=offer;return;}
        try{authWorker.execute(()->{
            final java.util.List<ReminderStore.Reminder> rows;
            try(ReminderStore local=new ReminderStore(this,owner,lease)){rows=local.guestImportCandidates(ticket);}
            catch(RuntimeException unavailable){return;}
            if(rows.isEmpty())return;
            runOnUiThread(()->{
                if(closed||!auth.localActionCurrent(owner,lease))return;
                if(!foreground){pendingGuestImportOffer=offer;return;}
                var shown=rows.subList(0,Math.min(50,rows.size()));
                CharSequence[] labels=new CharSequence[shown.size()];
                for(int i=0;i<shown.size();i++){
                    var item=shown.get(i);
                    labels[i]=item.title()+" · "+android.text.format.DateFormat.getDateFormat(this).format(new java.util.Date(item.due()))
                        +" "+android.text.format.DateFormat.getTimeFormat(this).format(new java.util.Date(item.due()));
                }
                boolean[] checks=new boolean[shown.size()];
                var ctx=com.pingmee.app.ui.AppLocale.context(this);
                var dialog=new android.app.AlertDialog.Builder(this).setTitle(ctx.getString(R.string.pm_guest_import_title))
                    .setMultiChoiceItems(labels,checks,(d,which,selected)->checks[which]=selected)
                    .setNegativeButton(ctx.getString(R.string.pm_guest_import_not_now),null)
                    .setPositiveButton(ctx.getString(R.string.pm_guest_import_selected),(d,which)->{
                        if(closed||!auth.localActionCurrent(owner,lease))return;
                        java.util.List<Long> selected=new java.util.ArrayList<>();
                        for(int i=0;i<checks.length;i++)if(checks[i])selected.add(shown.get(i).id());
                        if(selected.isEmpty())return;
                        try{authWorker.execute(()->{
                            try(ReminderStore local=new ReminderStore(this,owner,lease)){
                                for(long id:local.importGuestReminders(ticket,selected)){
                                    if(!auth.localActionCurrent(owner,lease))break;
                                    AlertEngine.schedule(this,local.get(id));
                                }
                                if(auth.localActionCurrent(owner,lease)){
                                    refreshPersonalSync();
                                    runOnUiThread(()->{if(!closed&&auth.localActionCurrent(owner,lease))render();});
                                }
                            }catch(RuntimeException failure){
                                runOnUiThread(()->{if(!closed&&auth.localActionCurrent(owner,lease))
                                    android.widget.Toast.makeText(this,ctx.getString(R.string.pm_action_unavailable_refresh_and_try_again),android.widget.Toast.LENGTH_SHORT).show();});
                            }
                        });}catch(java.util.concurrent.RejectedExecutionException closedHost){}
                    }).create();
                if(dialog.getWindow()!=null)dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
                dialog.show();
            });
        });}catch(java.util.concurrent.RejectedExecutionException closedHost){}
    }
    private void authMessage(AccountEvent incoming,boolean passwordSignIn){
        final String binding=auth==null?"":auth.sessionBinding();
        final AccountEvent event=incoming==AccountEvent.SUCCESS&&(auth==null||!auth.status().optBoolean("signedIn"))
            ?AccountEvent.ACCOUNT_CHANGED:incoming;
        if(event!=incoming&&!passwordSignIn)return;
        if(event==AccountEvent.SUCCESS){FamilyAlarmReceiver.pruneOtherOwners(this);refreshFamilyAlarms();FamilyPushSettings.refresh(this,auth);refreshCloudProfile();refreshPersonalSync();}
        if(event==AccountEvent.PROFILE_SAVED)refreshCloudProfile();
        final boolean accountTransition=event.sessionChanged();
        runOnUiThread(()->{
            if(closed||auth==null)return;
            if(!binding.equals(auth.sessionBinding())){
                invalidateVoiceContextIfChanged();
                if(passwordSignIn&&nativeUi!=null)nativeUi.accountEvent(AccountEvent.ACCOUNT_CHANGED,true);
                return;
            }
            invalidateVoiceContextIfChanged(accountTransition);
            if(accountTransition){if(taskRealtime!=null){taskRealtime.stop();taskRealtimeStarted=false;updateTaskRealtime();}closeDueReminder();com.pingmee.app.feature.widget.WidgetLifecycle.invalidate(this);}
            if(db!=null&&accountTransition){
                closeDueReminder();
                com.pingmee.app.feature.reminder.backup.ReminderBackupJob.cancel(this);
                queueAlarmRecovery();render();refreshPersonalSync();
            }
            if(nativeUi!=null)nativeUi.accountEvent(event,passwordSignIn);
            if(event==AccountEvent.SUCCESS){offerGuestImport(guestImport.getAndSet(null));warmSpeakTransport();}
            else if(event==AccountEvent.SIGNED_OUT||event==AccountEvent.SIGNED_OUT_LOCAL_ONLY){guestImport.set(null);pendingGuestImportOffer=null;}
        });
    }
    private void handleLoginIntent(Intent intent){
        if(auth==null||intent==null||!auth.accepts(intent)||closed)return;
        // Queue callbacks even when a refresh is underway; gateway clears the pending request only on successful exchange.
        try{authWorker.execute(()->{
            try{
                if(guestImport.get()==null)captureGuestImport();
                String state=auth.finish(intent);
                if("recovery".equals(state))runOnUiThread(this::showPasswordRecovery);
                else authMessage(AccountEvent.SUCCESS);
            }catch(Exception e){if(!auth.status().optBoolean("signedIn")&&!auth.recoveryReady())authMessage(AccountEvent.INVALID_LINK);}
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
                    if(done){dialog.dismiss();authMessage(serverRevoked?AccountEvent.PASSWORD_RESET:AccountEvent.PASSWORD_RESET_LOCAL_ONLY);}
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
        if(nativeUi==null||ws08WidgetTarget.isEmpty()||auth==null)return;
        String target=ws08WidgetTarget, token=ws08WidgetToken, owner=ws08WidgetOwner;
        ws08WidgetTarget="";ws08WidgetToken="";ws08WidgetOwner="";
        if(owner.equals(auth.utilityOwner())&&com.pingmee.app.feature.widget.ProductivityWidget.authorizeNavigation(this,owner,target,token)){
            nativeUi.openWidget(target);
        }
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        ws08TakeWidgetIntent(intent);
        takeAlertIntent(intent);
        takeFamilyIntent(intent);
        handleLoginIntent(intent);
        render();
    }
    private LiveVoice liveVoice;
    private volatile boolean foreground;
    private volatile int liveTag;
    private final com.pingmee.app.feature.voice.SpeakTransportWarmup voiceWarmup=new com.pingmee.app.feature.voice.SpeakTransportWarmup();
    private void warmSpeakTransport(){
        if(!closed&&foreground&&auth!=null&&liveVoice==null&&liveReminderAudioAllowed()
                &&auth.status().optBoolean("signedIn"))voiceWarmup.prepare(auth);
    }
    private static final int SPEAK_MIC_REQUEST=45;
    private record PendingVoiceStart(String owner,String binding,int tag) {}
    private PendingVoiceStart pendingVoiceStart;
    private boolean microphoneRequestInFlight,microphoneGrantReady;
    private void clearPendingVoiceStart(){
        pendingVoiceStart=null;
        microphoneGrantReady=false;
    }
    private void endLive(){
        clearPendingVoiceStart();liveTag++;
        if(liveVoice!=null){liveVoice.stop();liveVoice=null;}
    }
    private void showVoiceError(LiveVoiceState.Error error){
        if(nativeUi!=null)nativeUi.voiceError(error);
    }
    private void showVoiceEnded(){
        if(nativeUi!=null)nativeUi.liveEvents(()->!closed).stage(LiveVoiceState.Stage.ENDED,"");
    }
    private void startLive() {
        if(!foreground||closed||liveVoice!=null||pendingVoiceStart!=null)return;
        if(microphoneRequestInFlight){showVoiceEnded();return;}
        if(!GeminiSession.enabled(auth)){showVoiceError(LiveVoiceState.Error.SERVICE_UNAVAILABLE);return;}
        if(!liveReminderAudioAllowed()){showVoiceError(LiveVoiceState.Error.CONSENT_REQUIRED);return;}
        final String voiceOwner=auth.liveSpeakOwner();
        if(voiceOwner.isEmpty()){showVoiceError(LiveVoiceState.Error.SIGN_IN_REQUIRED);return;}
        if("guest".equals(voiceOwner)){
            try(ReminderStore guestDb=new ReminderStore(this,"guest",auth.utilitySessionLeaseV3())){
                if(guestDb.guestSpeakRemaining()==0){showVoiceError(LiveVoiceState.Error.GUEST_LIMIT);return;}
            }catch(RuntimeException unavailable){showVoiceError(LiveVoiceState.Error.SERVICE_UNAVAILABLE);return;}
        }
        final PendingVoiceStart start=new PendingVoiceStart(voiceOwner,voiceBinding(),++liveTag);
        if(!hasSpeakMicPermission()){
            pendingVoiceStart=start;
            microphoneRequestInFlight=true;
            try{requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},SPEAK_MIC_REQUEST);}
            catch(RuntimeException failed){
                microphoneRequestInFlight=false;clearPendingVoiceStart();
                showVoiceError(LiveVoiceState.Error.MICROPHONE_PERMISSION);
            }
            return;
        }
        connectLive(start.owner(),start.binding(),start.tag());
    }
    private boolean hasSpeakMicPermission(){
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED;
    }
    private boolean isCurrentVoiceStart(PendingVoiceStart start){
        return !closed&&auth!=null&&start.tag()==liveTag&&voiceBindingCurrent(start.binding())&&
                auth.liveSpeakCurrent(start.owner(),start.binding())&&liveReminderAudioAllowed();
    }
    private void resumePermittedSpeak(){
        if(!foreground||!microphoneGrantReady||pendingVoiceStart==null)return;
        final PendingVoiceStart start=pendingVoiceStart;
        clearPendingVoiceStart();
        if(isCurrentVoiceStart(start)&&hasSpeakMicPermission()&&liveVoice==null){
            connectLive(start.owner(),start.binding(),start.tag());
        }else if(!closed){showVoiceEnded();}
    }
    private boolean liveReminderAudioAllowed(){
        try{return new JSONObject(getPreferences(0).getString("ui_settings","{}")).optBoolean("liveReminderAudio",false);}catch(org.json.JSONException invalid){return false;}
    }
    private void connectLive(String voiceOwner,String binding,int tag){
        if(!auth.liveSpeakCurrent(voiceOwner,binding)){showVoiceError(LiveVoiceState.Error.SIGN_IN_REQUIRED);return;}
        if(!liveReminderAudioAllowed()){showVoiceError(LiveVoiceState.Error.CONSENT_REQUIRED);return;}
        String style="Auto";double rate=0.95;
        try{JSONObject prefs=new JSONObject(getPreferences(0).getString("ui_settings","{}"));style=VoicePreferenceRules.style(prefs.optString("style"));rate=prefs.optDouble("rate",0.95);}
        catch(org.json.JSONException invalid){showVoiceError(LiveVoiceState.Error.STYLE_UNAVAILABLE);return;}
        final String lease=auth.utilitySessionLeaseV3();
        java.util.function.BooleanSupplier active=()->!closed&&foreground&&tag==liveTag&&voiceBindingCurrent(binding)&&
                auth.localActionCurrent(voiceOwner,lease)&&liveReminderAudioAllowed();
        StructuredVoiceActions structured=new StructuredVoiceActions(this,auth,voiceOwner,lease,ZoneId.systemDefault());
        LiveVoiceState events=nativeUi.liveEvents(active);
        liveVoice=new LiveVoice(this,auth,"reminder","",voiceOwner,style,rate,active,(state,role,value)->runOnUiThread(()->{
            if(tag!=liveTag)return;
            if(!foreground||!voiceBindingCurrent(binding)||!auth.liveSpeakCurrent(voiceOwner,binding)){endLive();return;}
            if("done".equals(state)||"error".equals(state))liveVoice=null;
        }),structured,events,"MINIMAL");
        new Thread(liveVoice,"PingMee Live").start();
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        auth=new AuthGateway(this);
        db=new ReminderStore(this);
        lastVoiceContextOwner=currentVoiceOwner();
        lastVoiceContextBinding=voiceBinding();
        if(b==null)ws08TakeWidgetIntent(getIntent());
        backup=new ReminderBackup(this,auth,db);
        taskRealtime=new TaskRealtime(auth,()->{if(foreground&&!closed&&backup.enabled())refreshPersonalSync();});
        accountEnvelopePrefs=getSharedPreferences("remindai-account",MODE_PRIVATE);
        accountEnvelopePrefs.registerOnSharedPreferenceChangeListener(accountEnvelopeListener);
        if(b==null){takeAlertIntent(getIntent());takeFamilyIntent(getIntent());}
        else{alertTarget.set(b.getLong("pendingAlertTarget",0));String savedFamily=b.getString("pendingFamilyTarget");if(savedFamily!=null)familyTarget.set(Uri.parse(savedFamily));}
        AlertEngine.channel(this);
        nativeUi=com.pingmee.app.ui.NativeRoot.install(this);
        handleLoginIntent(getIntent());
        ws08DispatchWidget();
    }
    private Dialog dueReminderDialog;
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
            }}catch(Exception ignored){}finally{runOnUiThread(()->{if(!closed)render();});}
        });}catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    @Override public void onResume(){super.onResume();foreground=true;com.pingmee.app.feature.auth.AccountDeparture.enqueue(this);com.pingmee.app.feature.auth.AccountDeparture.checkPurges(this);updateTaskRealtime();invalidateVoiceContextIfChanged();DueReminderScreen.resumed(this);queueAlarmRecovery();render();refreshFamilyAlarms();FamilyPushSettings.refresh(this,auth);refreshCloudProfile();refreshAuth();showPasswordRecovery();authRefreshHandler.removeCallbacks(authRefreshTick);authRefreshHandler.postDelayed(authRefreshTick,60000L);backupHandler.removeCallbacks(backupTick);backupHandler.post(backupTick);resumePermittedSpeak();warmSpeakTransport();GuestImportOffer offer=pendingGuestImportOffer;pendingGuestImportOffer=null;offerGuestImport(offer);}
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
                    invalidateVoiceContextIfChanged(true);closeDueReminder();com.pingmee.app.feature.widget.WidgetLifecycle.invalidate(this);
                    com.pingmee.app.feature.reminder.backup.ReminderBackupJob.cancel(this);
                    if(db!=null)queueAlarmRecovery();
                    render();
                    if(auth.status().optBoolean("signedIn")){refreshCloudProfile();refreshPersonalSync();}
                });
            }
        });}catch(java.util.concurrent.RejectedExecutionException e){authBusy=false;}
    }
    private void startGoogleAuth(){
        if(closed||!foreground||auth==null||!auth.configured()||authBusy){authMessage(AccountEvent.UNAVAILABLE);return;}
        authBusy=true;
        try{authWorker.execute(()->{
            boolean enabled=false;
            AccountEvent reason=AccountEvent.GOOGLE_UNAVAILABLE;
            try{enabled=auth.googleEnabled();}catch(Exception e){reason=AccountEvent.NETWORK;}
            final boolean ready=enabled;
            final AccountEvent feedback=reason;
            runOnUiThread(()->{
                authBusy=false;
                if(closed||!foreground)return;
                if(!ready){authMessage(feedback);return;}
                try{captureGuestImport();auth.start();authMessage(AccountEvent.EXTERNAL_SIGN_IN);}
                catch(Exception e){authMessage(AccountEvent.GOOGLE_UNAVAILABLE);}
            });
        });}catch(java.util.concurrent.RejectedExecutionException e){authBusy=false;authMessage(AccountEvent.UNAVAILABLE);}
    }
    public void nativeAccountSignUp(String email,String password,JSONObject profile){
        changeAuth("signup",email,password,profile);
    }
    public void nativeUpdateProfile(String owner,String binding,JSONObject profile){
        if(auth==null||!auth.localActionCurrent(owner,binding))return;
        changeAuth("update_profile",owner,binding,profile);
    }
    private void changeAuth(String action,String email,String password){
        changeAuth(action,email,password,null);
    }
    private void changeAuth(String action,String email,String password,JSONObject profile){
        final boolean passwordSignIn="signin".equals(action);
        if(closed||!foreground||auth==null||!auth.configured()||authBusy){authMessage(AccountEvent.UNAVAILABLE,passwordSignIn);return;}
        authBusy=true;
        if(passwordSignIn&&nativeUi!=null)nativeUi.emailSignInStarted();
        try{authWorker.execute(()->{
            AccountEvent result;
            try{
                if("signin".equals(action)||"verify_signup".equals(action))captureGuestImport();
                result=switch(action){
                    case "logout" -> {
                        if(!com.pingmee.app.feature.auth.AuthSessionGate.matches(password,auth.sessionBinding()))yield AccountEvent.ACCOUNT_CHANGED;
                        familyTarget.set(null);FamilyRefreshJob.cancel(this);FamilyPushSettings.disable(this,auth);
                        boolean revoked=auth.signOut(password);
                        FamilyAlarmReceiver.clear(this);
                        yield revoked?AccountEvent.SIGNED_OUT:AccountEvent.SIGNED_OUT_LOCAL_ONLY;
                    }
                    case "delete_account" -> "in_review".equals(auth.requestAccountDeletion(email,password))?AccountEvent.DELETION_IN_REVIEW:AccountEvent.DELETION_PENDING;
                    case "deletion_status" -> switch(auth.readAccountDeletionStatus(email,password)){
                        case "in_review" -> AccountEvent.DELETION_IN_REVIEW;
                        case "pending" -> AccountEvent.DELETION_PENDING;
                        default -> AccountEvent.DELETION_NONE;
                    };
                    case "verify_signup" -> {auth.verifySignupCode(email,password);yield AccountEvent.SUCCESS;}
                    case "resend_signup" -> {auth.resendSignupCode(email);yield AccountEvent.RESEND_SENT;}
                    case "forgot_password" -> {auth.forgotPassword(email);yield AccountEvent.CHECK_EMAIL_RESET;}
                    case "update_profile" -> auth.saveBoundProfileDetails(email,password,profile)?AccountEvent.PROFILE_SAVED:AccountEvent.ACCOUNT_CHANGED;
                    case "signin","signup" -> "check_email".equals(auth.email("signup".equals(action),email,password,profile))?AccountEvent.CHECK_EMAIL_CODE:AccountEvent.SUCCESS;
                    default -> AccountEvent.UNAVAILABLE;
                };
            }catch(AuthGateway.Rejected e){
                result=passwordSignIn?AccountEvent.passwordRejection(e.code,e.passwordError):AccountEvent.rejected(action,e.code);
            }catch(IllegalArgumentException e){result=AccountEvent.INVALID_INPUT;}
             catch(Exception e){result="deletion_status".equals(action)||"delete_account".equals(action)?AccountEvent.DELETION_UNKNOWN:AccountEvent.NETWORK;}
            finally{authBusy=false;}
            if(("deletion_status".equals(action)||"delete_account".equals(action))&&!com.pingmee.app.feature.auth.AuthSessionGate.matches(password,auth.sessionBinding()))result=AccountEvent.ACCOUNT_CHANGED;
            if("update_profile".equals(action)&&!auth.localActionCurrent(email,password))result=AccountEvent.ACCOUNT_CHANGED;
            authMessage(result,passwordSignIn);
        });}catch(java.util.concurrent.RejectedExecutionException e){authBusy=false;authMessage(AccountEvent.UNAVAILABLE,passwordSignIn);}
    }
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putLong("pendingAlertTarget",alertTarget.get());Uri target=familyTarget.get();if(target!=null)b.putString("pendingFamilyTarget",target.toString());}
    @Override protected void onPause(){
        authRefreshHandler.removeCallbacks(authRefreshTick);
        backupHandler.removeCallbacks(backupTick);
        DueReminderScreen.paused(this);
        foreground=false;voiceWarmup.cancel();updateTaskRealtime();
        if(liveVoice!=null){endLive();showVoiceEnded();}
        super.onPause();
    }
    @Override protected void onStop(){
        // The permission overlay may pause the Activity. A full background stop
        // or Activity recreation invalidates the user's request to start speaking.
        if(pendingVoiceStart!=null){endLive();showVoiceEnded();}
        super.onStop();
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
    public void nativePhoto(int tag,String operation,String owner,String lease){
        if(auth==null||!auth.localActionCurrent(owner,lease)||!AuthGateway.STAGED_CLOUD_ENABLED)return;
        selectProfilePhoto(tag,operation,owner,auth.sessionBinding());
    }
    public void nativeDeletion(boolean request,String owner,String lease){
        if(auth==null||!auth.localActionCurrent(owner,lease)||!owner.equals(auth.familyOwner())
            ||!AuthGateway.STAGED_CLOUD_ENABLED)return;
        changeAuth(request?"delete_account":"deletion_status",owner,auth.sessionBinding());
    }
    private void selectProfilePhoto(int tag,String operation,String owner,String binding){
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
    private boolean photoBinding(String owner,String binding){
        return !closed&&auth!=null&&owner!=null&&!owner.isEmpty()&&owner.equals(auth.familyOwner())&&binding!=null&&!binding.isEmpty()&&binding.equals(auth.sessionBinding());
    }
    private void sendProfilePhoto(int tag,String owner,String binding,String image,String error){
        runOnUiThread(()->{if(photoBinding(owner,binding)){if(nativeUi!=null)nativeUi.photoResult(tag,owner,image,error);}});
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
        if(nativeUi!=null)nativeUi.detach(this);
        authRefreshHandler.removeCallbacks(authRefreshTick);
        if(accountEnvelopePrefs!=null)accountEnvelopePrefs.unregisterOnSharedPreferenceChangeListener(accountEnvelopeListener);
        backupHandler.removeCallbacks(backupTick);if(taskRealtime!=null)taskRealtime.close();if(backup!=null)backup.close();
        closed=true;endLive();voiceWarmup.close();alarmRecoveryWorker.shutdown();authWorker.shutdownNow();if(auth!=null)auth.close();db.close();
        super.onDestroy();
    }
    private void render(){
        if(nativeUi!=null){
            nativeUi.refresh();
            long id=alertTarget.getAndSet(0);if(id>0)nativeUi.openReminder(id);
            Uri target=familyTarget.getAndSet(null);
            if(target!=null){
                String row=FamilyAlarmReceiver.openTarget(this,target);
                if(!row.isEmpty())nativeUi.openFamilyPush(row);
            }
        }
        try{boolean privacy=new JSONObject(getPreferences(0).getString("ui_settings","{}")).optBoolean("privacy",false);com.pingmee.app.feature.widget.WidgetLifecycle.setPrivacy(this,privacy);}catch(Exception ignored){com.pingmee.app.feature.widget.WidgetLifecycle.invalidate(this);}
    }
    @Override protected void onPostResume(){
        super.onPostResume();
        if(recoveryDialog==null||!recoveryDialog.isShowing())askFirstNotifications();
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
        }else{
            Intent settings=new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName());
            try{startActivity(settings);}catch(ActivityNotFoundException ignored){}
        }
    }
    @Override public void onRequestPermissionsResult(int request,String[] names,int[] results){
        super.onRequestPermissionsResult(request,names,results);
        if(request==SPEAK_MIC_REQUEST){
            microphoneRequestInFlight=false;
            final PendingVoiceStart start=pendingVoiceStart;
            if(start==null)return; // closed Speak, signed out, went to background, or recreated
            if(!isCurrentVoiceStart(start)){clearPendingVoiceStart();if(!closed)showVoiceEnded();return;}
            if(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED&&hasSpeakMicPermission()){
                microphoneGrantReady=true;
                // Android can issue the callback before onResume() after the dialog.
                resumePermittedSpeak();
            }else{
                clearPendingVoiceStart();
                if(results.length==0)showVoiceEnded();
                else showVoiceError(LiveVoiceState.Error.MICROPHONE_PERMISSION);
            }
            return;
        }
        queueAlarmRecovery();render();
    }
    private String lastVoiceContextOwner="",lastVoiceContextBinding="";
    private String voiceBinding(){return auth==null?"":auth.sessionBinding();}
    private boolean voiceBindingCurrent(String expected){return expected!=null&&expected.equals(voiceBinding());}
    private void invalidateVoiceContextIfChanged(){invalidateVoiceContextIfChanged(false);}
    private void invalidateVoiceContextIfChanged(boolean force){
        String owner=currentVoiceOwner(),binding=voiceBinding();if(!force&&owner.equals(lastVoiceContextOwner)&&binding.equals(lastVoiceContextBinding))return;
        lastVoiceContextOwner=owner;lastVoiceContextBinding=binding;endLive();voiceWarmup.cancel();
        alertTarget.set(0L);
    }
    private String currentVoiceOwner(){
        if(auth==null)return "";
        synchronized(auth){return VoiceRecoveryRules.scopedLocalOwner(auth.status().optBoolean("signedIn",false),auth.familyOwner(),auth.utilityOwner());}
    }
}
