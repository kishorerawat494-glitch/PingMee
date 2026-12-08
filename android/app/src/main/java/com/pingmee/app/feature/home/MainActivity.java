package com.pingmee.app.feature.home;


import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.family.alarm.FamilyAlarmReceiver;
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
import com.pingmee.app.feature.reminder.data.SmartPlanner;
import com.pingmee.app.feature.reminder.data.TaskIconSync;
import com.pingmee.app.feature.voice.GeminiReminderTurn;
import com.pingmee.app.feature.voice.GeminiSession;
import com.pingmee.app.feature.voice.LiveVoice;
import com.pingmee.app.feature.voice.SoftSpeech;
import com.pingmee.app.feature.voice.SpeechLocaleRules;
import com.pingmee.app.feature.voice.VoiceDraft;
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
    private int syncHeartbeat;
    private final android.os.Handler backupHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable backupTick=new Runnable(){public void run(){
        if(!foreground||closed)return;
        if(taskRealtime!=null)taskRealtime.tick();
        if(syncHeartbeat++%3==0)refreshBackup(null);
        backupHandler.postDelayed(this,20000);
    }};
    private void refreshBackup(String consent){
        if(!closed&&auth!=null){ReminderStore.setOwner(this,auth.backupOwner());auth.retryUtilityV2();}
        if(!closed&&backup!=null)backup.refresh(consent,()->runOnUiThread(()->{if(!closed)render();}),
            ()->runOnUiThread(()->{if(!closed){AlertEngine.reconcile(this,db);render();}}));
    }
    private void confirmReminderBackup(){
        if(closed||!foreground||backup==null||!auth.status().optBoolean("signedIn",false))return;
        String owner=auth.backupOwner();
        if(owner.isEmpty())return;
        if(backup.enabled()){backup.pause(owner,this::render);return;}
        new AlertDialog.Builder(this).setTitle("Resume task sync")
            .setMessage("Sync changes for this account on all your devices. Reminders will still work offline on this phone.")
            .setNegativeButton("Cancel",null).setPositiveButton("Resume",(dlg,which)->refreshBackup(owner)).show();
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
        if("Signed in.".equals(event)){refreshCloudProfile();refreshBackup(null);if(taskRealtime!=null)taskRealtime.tick();}
        runOnUiThread(()->js("window.accountResult?.("+JSONObject.quote(event)+")"));
    }
    private void handleLoginIntent(Intent intent){
        if(auth==null||intent==null||!auth.accepts(intent))return;
        authBusy=true;
        try{authWorker.execute(()->{
            String result;
            try{auth.finish(intent);result="Signed in.";}
            catch(Exception e){result="Google sign-in wasn’t completed. Try again.";}
            finally{authBusy=false;}
            authMessage(result);
        });}catch(java.util.concurrent.RejectedExecutionException e){authBusy=false;}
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
    private final java.util.concurrent.atomic.AtomicReference<String> familyAlertTarget=new java.util.concurrent.atomic.AtomicReference<>("");
    private void takeFamilyAlert(Intent intent){
        String key=FamilyAlarmReceiver.target(intent);
        if(!key.isEmpty())familyAlertTarget.set(key);
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        takeAlertIntent(intent);
        takeFamilyAlert(intent);
        handleLoginIntent(intent);
        render();
    }
    private android.window.OnBackInvokedCallback backCallback;
    private LiveVoice liveVoice;
    private boolean foreground;
    private final java.util.concurrent.atomic.AtomicBoolean reminderOnlineBusy=new java.util.concurrent.atomic.AtomicBoolean();
    private boolean onlineReminderAllowed(){
        try{return GeminiSession.enabled(auth)&&new JSONObject(getPreferences(0).getString("ui_settings","{}")).optBoolean("onlineReminderHelp",false);}
        catch(Exception ignored){return false;}
    }
    private void onlineReminder(int id,String text){
        if(id<=0||closed||!foreground||!onlineReminderAllowed()||text==null||text.isBlank()||text.length()>8000||!reminderOnlineBusy.compareAndSet(false,true)){
            js("window.onlineReminderResult?.("+id+",null)");return;
        }
        Thread worker=new Thread(()->{
            JSONObject result=null;
            try{result=GeminiReminderTurn.run(auth,text);}catch(Exception ignored){}
            finally{reminderOnlineBusy.set(false);}
            String value=result==null?"null":result.toString();
            runOnUiThread(()->{if(!closed)js("window.onlineReminderResult?.("+id+","+value+")");});
        },"PingMee online reminder");worker.start();
    }
    private int liveTag;
    private String[] pendingLive;
    private void endLive(){
        pendingLive=null;liveTag++;
        if(liveVoice!=null){liveVoice.stop();liveVoice=null;}
    }
    private void startLive(String kind,String target) {
        if(!foreground||closed||liveVoice!=null)return;
        if(!GeminiSession.enabled(auth)){liveMessage("error","","Live voice is not available.");return;}
        if(!"talk".equals(kind)&&!"interpret".equals(kind)&&!"reminder".equals(kind))return;
        if("interpret".equals(kind)&&(!GeminiSession.targetSupported(target)))return;
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            pendingLive=new String[]{kind,target};
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},45);return;
        }
        stopVoice();if(tts!=null)tts.stop();
        int tag=++liveTag;
        liveVoice=new LiveVoice(auth,kind,target,(state,role,value)->runOnUiThread(()->{
            if(tag!=liveTag)return;
            if("done".equals(state)||"error".equals(state))liveVoice=null;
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
        ReminderStore.setOwner(this,auth.backupOwner());
        taskRealtime=new TaskRealtime(auth,()->{if(foreground&&!closed)refreshBackup(null);});
        if(!getPreferences(0).getBoolean("gemini_account_migrated",false)){
            clearGeminiAuto();getPreferences(0).edit().putBoolean("gemini_account_migrated",true).apply();
        }
        db=new ReminderStore(this);
        backup=new ReminderBackup(this,auth,db);
        if(b==null){takeAlertIntent(getIntent());takeFamilyAlert(getIntent());}
        else{alertTarget.set(b.getLong("pendingAlertTarget",0));familyAlertTarget.set(b.getString("pendingFamilyTarget",""));}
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
        // The bundled page owns the theme; avoid WebView forcing a second inversion.
        if(Build.VERSION.SDK_INT>=33)s.setAlgorithmicDarkeningAllowed(false);
        else if(Build.VERSION.SDK_INT>=29)s.setForceDark(WebSettings.FORCE_DARK_OFF);
        s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setBlockNetworkLoads(true);
        s.setJavaScriptCanOpenWindowsAutomatically(false);s.setSupportMultipleWindows(false);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest request){return true;}
            @Override public void onPageFinished(WebView v,String url){
                if(!loginIntentRestored){
                    loginIntentRestored=true;
                    handleLoginIntent(getIntent());
                }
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
        if(closed||!foreground||isFinishing()||isDestroyed()||!hasWindowFocus()
            ||(dueReminderDialog!=null&&dueReminderDialog.isShowing()))return;
        try{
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
        if(auth==null||!new FamilyGateway(auth).configured()||!auth.status().optBoolean("signedIn"))return;
        try{authWorker.execute(()->{
            try{
                FamilyGateway family=new FamilyGateway(auth);
                String owner=auth.backupOwner();
                Object payload=family.call("list_tasks",new JSONObject());
                if(payload instanceof JSONArray rows)FamilyAlarmReceiver.sync(this,family,rows,owner);
            }catch(Exception ignored){}
        });}catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    @Override public void onResume(){super.onResume();initMarket();foreground=true;DueReminderScreen.resumed(this);resumeGrantedVoice();AlertEngine.reconcile(this,db);render();refreshFamilyAlarms();refreshCloudProfile();syncHeartbeat=0;if(taskRealtime!=null)taskRealtime.start();backupHandler.removeCallbacks(backupTick);backupHandler.post(backupTick);}
    private volatile boolean googleAuthAvailable=false;
    private volatile long authProvidersChecked=0;
    private void refreshAuth(){
        if(auth==null||!auth.configured()||authBusy||closed)return;
        authBusy=true;
        try{authWorker.execute(()->{
            try{if(auth.refreshIfNeeded())runOnUiThread(this::render);}
            catch(Exception ignored){}
            finally{authBusy=false;}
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
        if(auth!=null&&auth.loginQa()&&!"signin".equals(action)&&!"logout".equals(action)){
            authMessage("This build tests sign-in with an existing email account only.");return;
        }
        if(closed||!foreground||auth==null||!auth.configured()||authBusy){authMessage("Please try again.");return;}
        authBusy=true;
        try{authWorker.execute(()->{
            String result;
            try{
                if("logout".equals(action)){FamilyAlarmReceiver.clear(this);auth.signOut();clearGeminiAuto();result="Signed out.";}
                else if("delete_account".equals(action)){auth.requestAccountDeletion();FamilyAlarmReceiver.clear(this);clearGeminiAuto();result="Account deletion requested.";}
                else if("verify_signup".equals(action)){auth.verifySignupCode(email,password);result="Signed in.";}
                else if("resend_signup".equals(action)){auth.resendSignupCode(email);result="If your email is awaiting confirmation, a new message is on its way.";}
                else if("forgot_password".equals(action)){auth.forgotPassword(email);result="Check your email for a password reset link.";}

                else {
                    boolean create="signup".equals(action);
                    String status=auth.email(create,email,password);
                    result="check_email".equals(status)?"Check your email to confirm, then sign in.":"Signed in.";
                }
            }catch(AuthGateway.Rejected e){
                result=e.code==429?"Too many requests. Try again later.":
                    "verify_signup".equals(action)?(e.code>=500?"Could not connect. Check your internet and try again.":"That code is invalid or expired. Check it or request a new one."):
                    "resend_signup".equals(action)?(e.code>=500?"Could not connect. Check your internet and try again.":"If your email is awaiting confirmation, a new message is on its way."):
                    "forgot_password".equals(action)?(e.code>=500?"Could not connect. Check your internet and try again.":"Check your email for a password reset link."):
                    "signup".equals(action)?"Could not create your account. Try again later.":"Check your email and password, and confirm your email first.";
            }catch(Exception e){result="Could not connect. Check your internet and try again.";}
            finally{authBusy=false;}
            authMessage(result);
        });}catch(java.util.concurrent.RejectedExecutionException e){authBusy=false;authMessage("Please try again.");}
    }
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putLong("pendingAlertTarget",alertTarget.get());b.putString("pendingFamilyTarget",familyAlertTarget.get());}
    @Override protected void onPause(){
        backupHandler.removeCallbacks(backupTick);
        if(taskRealtime!=null)taskRealtime.stop();
        stopAlarmVoicePreview();
        DueReminderScreen.paused(this);
        boolean interrupted=recognizer!=null||sessionLocale!=null;
        clearVoiceSession();
        foreground=false;
        if(replyTurn>0){replyDone(replyTurn,false);if(tts!=null)tts.stop();}
        if(recognizer!=null)stopVoice();
        if(interrupted&&pendingVoice==null)voiceStatus("Tap to continue.","paused");
        if(liveVoice!=null){endLive();liveMessage("done","","Live stopped when the app left the foreground.");}
        if(uiFeedback!=null)uiFeedback.stop();
        super.onPause();
    }
    @Override public void onDestroy(){
        backupHandler.removeCallbacks(backupTick);if(taskRealtime!=null)taskRealtime.close();if(backup!=null)backup.close();
        if(Build.VERSION.SDK_INT>=33&&backCallback!=null)getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backCallback);
        closed=true;endLive();authWorker.shutdownNow();if(auth!=null)auth.close();stopVoice();if(tts!=null)tts.shutdown();db.close();
        if(web!=null){web.removeJavascriptInterface("RemindNative");((ViewGroup)web.getParent()).removeView(web);web.destroy();web=null;}
        if(uiFeedback!=null)uiFeedback.close();
        super.onDestroy();
    }
    @Override public void onBackPressed(){js("window.remindBack?.()");}
    private void js(String script){if(!closed && web!=null)web.evaluateJavascript(script,null);}
    private void render(){js("window.refreshNative?.()");}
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
    private void scheduleSaved(ReminderStore store,java.util.List<Long> ids) throws JSONException {
        JSONArray results=new JSONArray();
        for(long id:ids){
            var reminder=store.get(id);
            results.put(new JSONObject().put("id",Long.toString(id))
                .put("status",AlertEngine.schedule(this,reminder))
                .put("display",AlertEngine.presentation(this,reminder)));
        }
        lastSavedAlerts=results;
    }
    private org.json.JSONObject snapshot() throws JSONException{
        JSONObject root=new JSONObject();
        JSONArray tasks=new JSONArray(),events=new JSONArray();
        ZoneId zone=ZoneId.systemDefault();
        try(ReminderStore store=new ReminderStore(MainActivity.this)){
            for(ReminderStore.Reminder r:store.all()){
                boolean event=!r.eventType.isEmpty();
                LocalDateTime local=Instant.ofEpochMilli(event?r.anchor:r.due()).atZone(event?ZoneId.of(r.zone):zone).toLocalDateTime();
                JSONObject item=new JSONObject().put("id",Long.toString(r.id())).put("title",r.title())
                    .put("notes",r.notes).put("cloudId",r.cloudId).put("alarmSpokenType",!event&&AlarmMode.speakTypeWhenLocked(this,r.id())).put("alarmVoice",!event&&AlarmMode.voiceEnabled(this,r.id())).put("alarmMode",!event&&AlarmMode.enabled(this,r.id())).put("date",local.toLocalDate().toString()).put("time",local.toLocalTime().truncatedTo(java.time.temporal.ChronoUnit.MINUTES).toString())
                    .put("category",r.category).put("done",r.state().equals("done")).put("status",r.state()).put("alarmSchedule",AlertEngine.lastSchedule(this,r))
                    .put("repeat",r.repeat.equals("Once")?"none":r.repeat.toLowerCase(Locale.ROOT))
                    .put("priority",r.priority.equals("Normal")?"medium":r.priority.toLowerCase(Locale.ROOT));
                if(event){events.put(item.put("type",r.eventType).put("advanceDays",r.advanceDays).put("nextDate",Instant.ofEpochMilli(r.due()).atZone(ZoneId.of(r.zone)).toLocalDate().plusDays(r.advanceDays).toString()));}
                else tasks.put(item);
            }
        }
        String saved=getPreferences(0).getString("ui_settings","{}");
        JSONObject settings=new JSONObject(saved), details=new JSONObject();
        try{if(auth!=null)details=auth.profileDetails(settings);}catch(Exception ignored){}
        return root.put("reminderBackupStatus",backup==null?"":backup.status()).put("reminderBackupEnabled",backup!=null&&backup.enabled()).put("lastSavedAlerts",lastSavedAlerts).put("offlineRelease",auth==null||!new FamilyGateway(auth).configured()).put("alarmModeSupported",true).put("alarmVoiceAvailable",AlarmVoice.available(this)).put("alarmFullScreen",AlarmMode.fullScreenAllowed(this)).put("checklists",new JSONArray(getPreferences(0).getString("smart_checklists","[]"))).put("tasks",tasks).put("events",events).put("settings",settings).put("profileDetails",details).put("profileTimeZone",java.time.ZoneId.systemDefault().getId())
            .put("marketRegion",marketRegion).put("marketLanguage",marketLanguage).put("marketNeedsChoice",marketNeedsChoice).put("weekStartsOn",weekStartsOn).put("clock24",android.text.format.DateFormat.is24HourFormat(this))
            .put("notifications",AlertEngine.allowed(this)).put("exact",AlertEngine.exact(this))
            .put("systemDark",(getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES);
    }
    private volatile String lastAssistantSave="";
    private final Map<Long,ReminderStore.Reminder[]> swipeUndo = new LinkedHashMap<>();
    private final class UiBridge {
        @JavascriptInterface public void reminderBackup(){runOnUiThread(()->confirmReminderBackup());}
        @JavascriptInterface public void refreshTaskIcons(){runOnUiThread(()->{
            if(closed||auth==null||!auth.configured())return;
            if(taskIconSync==null)taskIconSync=new TaskIconSync(MainActivity.this,auth);
            taskIconSync.refresh(result->runOnUiThread(()->{
                if(!closed)js("window.taskIconCatalogUpdated?.("+result.toString()+")");
            }));
        });}
        @JavascriptInterface public String accountInfo(){
            if(auth==null)return "{}";
            try{return auth.status().put("googleEnabled",googleAuthAvailable).toString();}
            catch(org.json.JSONException ignored){return auth.status().toString();}
        }
        @JavascriptInterface public boolean familyConfigured(){
            return auth!=null&&new FamilyGateway(auth).configured();
        }
        @JavascriptInterface public void familyCall(int tag,String action,String input){
            if(closed||!foreground||tag<=0||action==null||input==null||input.length()>6000
                ||!action.matches("list_groups|create_group|join|invite|members|allow|revoke|assign|list_tasks|task_info|done|decline|cancel"))return;
            try{authWorker.execute(()->{
                String result="null",error="null";
                try{
                    FamilyGateway family=new FamilyGateway(auth);
                    String owner=auth.backupOwner();
                    Object payload=family.call(action,new JSONObject(input));
                    if(!"list_tasks".equals(action)&&!owner.equals(auth.backupOwner()))throw new java.io.IOException("unauthorized");
                    if("list_tasks".equals(action)&&payload instanceof JSONArray rows){
                        if(!owner.equals(auth.backupOwner()))throw new java.io.IOException("unauthorized");
                        FamilyAlarmReceiver.sync(MainActivity.this,family,rows,owner);
                    }
                    result=new JSONObject().put("data",payload).toString();
                }catch(Exception problem){
                    String kind=problem.getMessage();
                    error=JSONObject.quote("denied".equals(kind)||"invalid".equals(kind)||"unauthorized".equals(kind)?kind:"unavailable");
                }
                final String response=result,failure=error;
                runOnUiThread(()->{if(!closed)js("window.familyResult?.("+tag+","+response+","+failure+")");});
            });}catch(java.util.concurrent.RejectedExecutionException ignored){}
        }
        @JavascriptInterface public void googleAccount(){runOnUiThread(()->startGoogleAuth());}
        @JavascriptInterface public void emailAccount(String action,String email,String password){
            if(!"signin".equals(action)&&!"signup".equals(action)&&!"logout".equals(action))return;
            runOnUiThread(()->changeAuth(action,email,password));
        }
        @JavascriptInterface public void forgotPassword(String email){
            if(email==null||email.length()>254)return;
            runOnUiThread(()->changeAuth("forgot_password",email,""));
        }
        @JavascriptInterface public void deleteAccount(){
            runOnUiThread(()->changeAuth("delete_account","",""));
        }
        @JavascriptInterface public void utilitySync(String op,String payload){
            if(closed||auth==null||!auth.configured()||payload==null||payload.length()>4096)return;
            try{
                JSONObject d=new JSONObject(payload);
                switch(op){
                    case "insert_expense" -> auth.syncUtilityV2(op,new JSONObject().put("id",d.optString("id")).put("title",d.optString("title")).put("amount",d.optDouble("amount",0)).put("spent_on",d.optString("date")).put("category",d.optString("cat","general")).put("currency_code","INR"));
                    case "insert_note" -> auth.syncUtilityV2(op,new JSONObject().put("id",d.optString("id")).put("content",d.optString("text")));
                    case "save_quick_note" -> auth.syncUtilityV2(op,d);
                    case "delete_note", "delete_expense" -> auth.syncUtilityV2(op,new JSONObject().put("id",d.optString("id")));
                }
            }catch(Exception ignored){}
        }

        @JavascriptInterface public void signupCode(String action,String email,String code){
            if(email==null||email.length()>254)return;
            if("verify".equals(action)&&code!=null&&code.matches("[0-9]{6}"))
                runOnUiThread(()->changeAuth("verify_signup",email,code));
            else if("resend".equals(action))
                runOnUiThread(()->changeAuth("resend_signup",email,""));
        }

        @JavascriptInterface public String takeFamilyAlertTarget(){return familyAlertTarget.getAndSet("");}
        @JavascriptInterface public String takeAlertTarget(){
            long id=alertTarget.getAndSet(0);
            return id==0?"":Long.toString(id);
        }
        @JavascriptInterface public void onlineReminderTurn(int id,String text){runOnUiThread(()->onlineReminder(id,text));}
        @JavascriptInterface public boolean liveEnabled(){return !closed&&GeminiSession.enabled(auth);}
        @JavascriptInterface public void liveStart(String kind,String target){runOnUiThread(()->startLive(kind,target));}
        @JavascriptInterface public void liveStop(){runOnUiThread(()->endLive());}
        @JavascriptInterface public String state(){
            try{return snapshot().toString();}catch(RuntimeException|JSONException e){return "{\"error\":\"Could not read your reminders.\"}";}
        }
        @JavascriptInterface public String write(String action,String input){
            if(closed||input==null||input.length()>8000)return "Request unavailable.";
            try(ReminderStore store=new ReminderStore(MainActivity.this)){
                JSONObject data=new JSONObject(input);
                ReminderStore.Reminder r=store.get(data.optLong("id",-1));
                if(data.has("id")&&!data.isNull("id")&&!data.optString("id").isEmpty()&&r==null)return "This reminder no longer exists.";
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
                        JSONArray lists=new JSONArray(getPreferences(0).getString("smart_checklists","[]"));
                        if(lists.length()>=60)return "Remove an old checklist before creating another.";
                        lists.put(new JSONObject().put("id",UUID.randomUUID().toString()).put("title",title).put("steps",steps));
                        if(!getPreferences(0).edit().putString("smart_checklists",lists.toString()).commit())return "Could not save the checklist.";
                    }
                    case "toggleChecklist", "deleteChecklist" -> {
                        String id=data.optString("checklist");
                        JSONArray lists=new JSONArray(getPreferences(0).getString("smart_checklists","[]"));
                        int index=-1;for(int i=0;i<lists.length();i++)if(id.equals(lists.getJSONObject(i).optString("id"))){index=i;break;}
                        if(index<0)return "This checklist no longer exists.";
                        if(action.equals("deleteChecklist"))lists.remove(index);
                        else {
                            JSONArray steps=lists.getJSONObject(index).getJSONArray("steps");int at=data.optInt("index",-1);
                            if(at<0||at>=steps.length())return "This step no longer exists.";
                            JSONObject step=steps.getJSONObject(at);step.put("done",!step.optBoolean("done"));
                        }
                        if(!getPreferences(0).edit().putString("smart_checklists",lists.toString()).commit())return "Could not save the change.";
                    }
                    case "undoAssistant" -> {
                        if(lastAssistantSave.isEmpty())return "There is nothing to undo.";
                        long id=Long.parseLong(lastAssistantSave); ReminderStore.Reminder item=store.get(id);
                        if(item==null||item.rev()!=1||!item.state().equals("pending"))return "This reminder has already changed. Manage it in Tasks.";
                        if(!store.delete(item))return "Could not undo this reminder.";
                        AlarmMode.select(MainActivity.this,id,false);AlertEngine.clear(MainActivity.this,id);lastAssistantSave="";
                    }
                    case "saveVoiceBatch", "saveManualBatch" -> {return saveReminderBatch(data,store,action.equals("saveVoiceBatch"));}
                    case "undoVoiceBatch" -> {
                        if(!store.deleteVoiceBatch(voiceBatchUndo))return "Those reminders have changed. Manage them in Tasks.";
                        for(long id:voiceBatchUndo){AlarmMode.select(MainActivity.this,id,false);AlertEngine.clear(MainActivity.this,id);}
                        voiceBatchUndo=java.util.Collections.emptyList();
                    }
                    case "save" -> {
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
                        if(assistant&&r==null){
                            final long slot=when;
                            for(ReminderStore.Reminder existing:store.all()){
                                if(!existing.state().equals("done")&&existing.due()==slot){
                                    if(existing.title().equalsIgnoreCase(title))return "This reminder already exists at that time.";
                                    return "Another reminder is set for that time. Review before saving.";
                                }
                            }
                        }
                        long id;
                        if(r==null)id="voice".equals(data.optString("inputMethod"))?store.addSpoken(title,when,anchor,repeat,recurrenceZone,priority,cat,kind,advanceDays,notes):store.add(title,when,anchor,repeat,recurrenceZone,priority,cat,kind,advanceDays,notes);
                        else {
                            if(!store.edit(r,title,when,anchor,repeat,recurrenceZone,priority,cat,kind,advanceDays,notes))return "This reminder changed. Reopen it and try again.";
                            id=r.id();AlertEngine.clear(MainActivity.this,id);
                        }
                        if(!event&&(r==null||data.has("alarmMode"))){
                            boolean alarm=data.optBoolean("alarmMode",true);
                            AlarmMode.select(MainActivity.this,id,alarm);
                            if(alarm&&data.has("alarmVoice"))
                                AlarmMode.selectVoice(MainActivity.this,id,"voice".equals(data.optString("alarmVoice")));
                            if(alarm&&data.has("alarmSpokenType"))
                                AlarmMode.selectSpokenType(MainActivity.this,id,data.optBoolean("alarmSpokenType",false));
                        }
                        scheduleSaved(store,java.util.List.of(id));
                        if(assistant&&r==null)lastAssistantSave=Long.toString(id);
                        confirmedFeedback(assistant);
                    }
                    case "delete" -> {
                        if(r==null||!store.delete(r))return "This reminder changed. Try again.";
                        AlarmMode.select(MainActivity.this,r.id(),false);
                        AlertEngine.clear(MainActivity.this,r.id());
                    }
                    case "done" -> {
                        if(r==null||r.state().equals("done")||!AlertEngine.advance(MainActivity.this,store,r))return "This reminder changed. Try again.";
                        ReminderStore.Reminder current=store.get(r.id());
                        if(current!=null){if(swipeUndo.size()>=100)swipeUndo.remove(swipeUndo.keySet().iterator().next());swipeUndo.put(r.id(),new ReminderStore.Reminder[]{r,current});}
                        confirmedFeedback(false);
                    }
                    case "undoDone" -> {
                        ReminderStore.Reminder[] record=r==null?null:swipeUndo.get(r.id());
                        if(record==null||r.rev()!=record[1].rev()||!r.state().equals(record[1].state()))return "This reminder changed since completion.";
                        if(!store.restoreCompletion(record[0],r))return "Could not undo this completion.";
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
                        try{if(!auth.saveProfileDetails(new JSONObject().put("name",name).put("phone",phone).put("country",country)))return "Could not save your profile.";}
                        catch(Exception ignored){return "Could not save your profile.";}
                        refreshCloudProfile();
                    }
                    case "settings" -> {
                        JSONObject settings=new JSONObject().put("language",lang(data.optString("language"))).put("input",lang(data.optString("input")))
                            .put("inputAuto",data.optBoolean("inputAuto",true)).put("welcomeSeen",data.optBoolean("welcomeSeen",false)).put("voice",data.optBoolean("voice",true)).put("soundEffects",data.optBoolean("soundEffects",false)).put("setupLanguageSeen",data.optBoolean("setupLanguageSeen",false)).put("uiLocale",oneOf(data.optString("uiLocale","auto"),"auto","en","hi","ru","es","pt","fr","de","ar","id","zh","ja")).put("theme","dark".equals(data.optString("theme"))?"dark":"light").put("dark",data.optBoolean("dark")).put("privacy",data.optBoolean("privacy"))
                            .put("rate",Math.max(0.75,Math.min(1.25,data.optDouble("rate",0.95))))
                            .put("voiceName",data.optString("voiceName","").substring(0,Math.min(180,data.optString("voiceName","").length())))
                            .put("style",oneOf(data.optString("style","Auto"),"Auto","Male","Female"));
                        String profileName=data.optString("profileName","").replaceAll("[\\p{Cntrl}]","").trim();
                        JSONArray seen=new JSONArray(); JSONArray incoming=data.optJSONArray("seenAlerts");
                        if(incoming!=null)for(int i=Math.max(0,incoming.length()-100);i<incoming.length();i++){
                            String item=incoming.optString(i,"");
                            if(item.matches("[0-9]+[|][0-9]{4}-[0-9]{2}-[0-9]{2}[|][0-9]{2}:[0-9]{2}[|](notified|missed)"))seen.put(item);
                        }
                        String country=data.optString("profileCountry","").toUpperCase(Locale.ROOT);
                        if(!java.util.Arrays.asList(Locale.getISOCountries()).contains(country)) country="";
                        settings.put("profileCountry",country);
                        settings.put("onlineReminderHelp",data.optBoolean("onlineReminderHelp",false));
                        settings.put("profileName",profileName.substring(0,Math.min(profileName.length(),60))).put("seenAlerts",seen);
                        if(!getPreferences(0).edit().putString("ui_settings",settings.toString()).commit())return "Could not save settings.";
                        if(settings.optBoolean("soundEffects",false))runOnUiThread(()->{if(!closed&&uiFeedback!=null)uiFeedback.prepare();});
                    }
                    default -> {return "Unsupported action.";}
                }
                if(!"settings".equals(action))runOnUiThread(()->refreshBackup(null));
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
                        if(!v.isNetworkConnectionRequired()&&v.getLocale().getLanguage().equals(locale))items.put(v.getName());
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
        @JavascriptInterface public void open(String action,String language){runOnUiThread(()->{
            if(closed)return;
            switch(action){
                case "notifications" -> askNotifications();
                case "notifications-first" -> askFirstNotifications();
                case "alarms" -> alarmSettings();
                case "alert-channel" -> alertChannelSettings(language);
                case "alarm-voice-preview" -> {stopAlarmVoicePreview();alarmVoicePreview=AlarmVoice.preview(MainActivity.this);}
                case "alarm-voice-stop" -> stopAlarmVoicePreview();
                case "alarm-full-screen" -> fullScreenAlarmSettings();
                case "voice-session" -> {try{boolean auto=language!=null&&language.startsWith("auto:");beginVoiceSession(Locale.forLanguageTag(lang(auto?language.substring(5):language)),auto);}catch(IllegalArgumentException ignored){failVoiceSession("Voice language unavailable.");}}
                case "voice" -> {clearVoiceSession();try{boolean auto=language!=null&&language.startsWith("auto:");startVoice(Locale.forLanguageTag(lang(auto?language.substring(5):language)),auto);}catch(IllegalArgumentException ignored){voiceStatus("Voice language unavailable","language");}}
                case "voice-stop" -> {pendingVoice=null;pendingVoiceAuto=false;pendingVoiceSession=false;voicePermissionReady=false;clearVoiceSession();stopVoice();}
                case "voice-finish" -> {
                    if(sessionLocale!=null){finishVoiceSession();return;}
                    if(recognizer!=null)try{recognizer.stopListening();}
                    catch(RuntimeException ex){stopVoice();voiceStatus("Could not finish listening.");}
                }
                case "speech-stop" -> {replyDone(replyTurn,false);if(tts!=null)tts.stop();}
                case "batch" -> batchPlan();
                case "exit" -> finish();
                default -> {}
            }
        });}
        @JavascriptInterface public void speak(String phrase,String language){runOnUiThread(()->speakPhrase(phrase,language,0));}
        @JavascriptInterface public void speakAssistant(String phrase,String language){runOnUiThread(()->speakPhrase(phrase,language,0,true));}
        @JavascriptInterface public void speakTurn(int id,String phrase,String language){
            runOnUiThread(()->{if(id>0)speakPhrase(phrase,language,id);});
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
            if(!SoftSpeech.selectVoice(tts,loc,prefs.optString("voiceName",""))){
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
    private void batchPlan(){
        EditText e=new EditText(this);e.setMinLines(5);e.setGravity(android.view.Gravity.TOP);
        e.setHint("yyyy-MM-dd HH:mm | Reminder title");
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(3000)});
        LinearLayout f=column();pad(f,16,5);
        add(f,txt(NativeCopy.text(this,"Enter one task per line, for the next 7 calendar days. Review before saving."),14,MUTED,false),0);
        add(f,e,4);
        AlertDialog d=new AlertDialog.Builder(this).setTitle(NativeCopy.text(this,"Plan a week")).setView(wrapForm(f))
            .setNegativeButton(NativeCopy.text(this,"Cancel"),null).setPositiveButton(NativeCopy.text(this,"Review"),null).create();
        d.setOnShowListener(ignore->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            java.time.ZoneId z=java.time.ZoneId.systemDefault();
            java.time.LocalDate today=java.time.LocalDate.now(z);
            java.time.format.DateTimeFormatter fmt=java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm",java.util.Locale.ROOT)
                .withResolverStyle(java.time.format.ResolverStyle.STRICT);
            java.util.ArrayList<String> titles=new java.util.ArrayList<>();
            java.util.ArrayList<Long> times=new java.util.ArrayList<>();java.util.HashSet<String> seen=new java.util.HashSet<>();
            for(ReminderStore.Reminder existing:db.all())
                if(!existing.state().equals("done"))seen.add(existing.due()+"|"+existing.title().toLowerCase(java.util.Locale.ROOT));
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
                    java.util.List<Long> ids=db.addBatch(titles,times,z.getId());
                    for(long id:ids)AlarmMode.select(this,id,true);
                    try { scheduleSaved(db,ids); } catch(JSONException ignored) {}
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
    private String sessionTag="";
    private boolean sessionDetected;
    private SpeechLocaleRules.Selection sessionSelection;
    private final Runnable quietSession=this::finishVoiceSession;
    private final Runnable restartSession=()->{if(sessionLocale!=null&&foreground&&!sessionFinalizing&&recognizer==null)startVoice(sessionLocale,sessionAuto);};
    private final Runnable timeoutSession=()->{if(sessionLocale!=null)failVoiceSession("Listening stopped. Try fewer reminders at a time.");};
    private final Runnable timedOutFinal=()->{if(sessionLocale!=null&&sessionFinalizing){if(sessionHeard)failVoiceSession("I missed the end. Please try again.");else deliverVoiceSession();}};
    private void clearVoiceSession(){
        voiceSessionHandler.removeCallbacks(quietSession);voiceSessionHandler.removeCallbacks(restartSession);
        voiceSessionHandler.removeCallbacks(timeoutSession);voiceSessionHandler.removeCallbacks(timedOutFinal);
        sessionLocale=null;sessionSelection=null;sessionFinalizing=false;sessionHeard=false;sessionReady=false;voiceChunks.clear();sessionTag="";sessionDetected=false;
    }
    private void failVoiceSession(String text){clearVoiceSession();stopVoice();voiceStatus(text);}
    private void beginVoiceSession(Locale loc,boolean auto){
        clearVoiceSession();sessionLocale=loc;sessionAuto=auto;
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
        boolean detected=sessionDetected;
        clearVoiceSession();stopVoice();
        if(result.isBlank())voiceStatus("Didn’t hear anything.");
        else if(foreground&&!closed)js("window.plannerVoiceSessionResult?.("+JSONObject.quote(result)+","+JSONObject.quote(tag)+","+detected+")");
    }
    private java.util.List<Long> voiceBatchUndo=java.util.Collections.emptyList();
    private String saveReminderBatch(JSONObject data,ReminderStore store,boolean byVoice)throws JSONException {
        JSONArray rows=data.optJSONArray("rows");
        if(rows==null||rows.length()<2||rows.length()>(byVoice?6:20))
            return byVoice?"Say two to six reminders at a time.":"Add between 2 and 20 reminders.";
        ZoneId zone=ZoneId.systemDefault();long now=System.currentTimeMillis();
        java.util.ArrayList<String> titles=new java.util.ArrayList<>(), notes=new java.util.ArrayList<>();
        java.util.ArrayList<Long> times=new java.util.ArrayList<>();
        java.util.ArrayList<Boolean> alarmModes=new java.util.ArrayList<>();
        java.util.HashSet<String> seen=new java.util.HashSet<>();
        for(ReminderStore.Reminder old:store.all())if(!old.state().equals("done"))seen.add(old.due()+"|"+old.title().trim().toLowerCase(Locale.ROOT));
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
            if(!seen.add(due+"|"+title.toLowerCase(Locale.ROOT)))return "One of these reminders already exists. Nothing saved.";
            String note=row.optString("notes").trim();if(note.length()>1000)return "Notes can contain up to 1,000 characters.";
            titles.add(title);notes.add(note);times.add(due);alarmModes.add(row.optBoolean("alarmMode",true));
        }
        java.util.List<Long> saved=byVoice?store.addVoiceBatch(titles,times,notes,zone.getId()):store.addBatch(titles,times,zone.getId());
        if(byVoice)voiceBatchUndo=saved;
        for(int i=0;i<saved.size();i++)if(alarmModes.get(i))AlarmMode.select(this,saved.get(i),true);
        scheduleSaved(store,saved);
        confirmedFeedback(byVoice);
        return "";
    }
    private void stopVoice(){
        if(recognizer!=null){android.speech.SpeechRecognizer active=recognizer;recognizer=null;active.cancel();active.destroy();}
    }
    @Override protected void onStop(){
        if(recognizer!=null){stopVoice();voiceStatus("Tap to speak");}
        super.onStop();
    }
    private void resumeGrantedVoice(){
        if(!foreground||!voicePermissionReady||pendingVoice==null)return;
        Locale loc=pendingVoice;boolean auto=pendingVoiceAuto,batch=pendingVoiceSession;
        pendingVoice=null;pendingVoiceAuto=false;pendingVoiceSession=false;voicePermissionReady=false;
        if(batch)beginVoiceSession(loc,auto);else startVoice(loc,auto);
    }
    private void startVoice(Locale loc,boolean auto){
        if(!foreground){clearVoiceSession();voiceStatus("Tap to speak");return;}
        if(Build.VERSION.SDK_INT<31||!android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(this)){
            clearVoiceSession();voiceStatus("Offline voice unavailable.");
            return;
        }
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            pendingVoice=loc;pendingVoiceAuto=auto;pendingVoiceSession=sessionLocale!=null;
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
                    if(detected.isEmpty())return;
                    int switched=data.getInt(android.speech.SpeechRecognizer.LANGUAGE_SWITCH_RESULT,0);
                    if(switched==android.speech.SpeechRecognizer.LANGUAGE_SWITCH_RESULT_SUCCEEDED ||
                       allowed.stream().anyMatch(x->SpeechLocaleRules.language(x).equals(SpeechLocaleRules.language(detected)))){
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
            else if(auto&&Build.VERSION.SDK_INT>=34){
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
