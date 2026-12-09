package com.pingmee.app.feature.reminder.alarm;


import com.pingmee.app.feature.reminder.data.ReminderStore;
import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.WindowManager;

public final class AlarmReminderActivity extends Activity {
    private Dialog screen;
    private android.content.SharedPreferences accountPrefs;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener listener=(p,k)->{
        if("account".equals(k)||"utility_guest_epoch".equals(k))runOnUiThread(()->{closeScreen();finish();});
    };
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        accountPrefs=getSharedPreferences("remindai-account",MODE_PRIVATE);accountPrefs.registerOnSharedPreferenceChangeListener(listener);
        showAlarm(getIntent());
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        showAlarm(intent);
    }
    private long activeId=-1L;
    private int activeRevision=-1;
    private void showAlarm(Intent intent){
        if(intent==null){if(screen==null)finish();return;}
        try(ReminderStore store=new ReminderStore(this)){
            var reminder=store.get(intent.getLongExtra("id",-1));
            if(reminder==null||reminder.rev()!=intent.getIntExtra("rev",-1)||!AlarmMode.awaiting(this,reminder)){
                closeScreen();finish();
                return;
            }
            setIntent(intent);
            if(screen!=null&&screen.isShowing()&&activeId==reminder.id()&&activeRevision==reminder.rev())return;
            closeScreen();
            activeId=reminder.id();activeRevision=reminder.rev();
            if(Build.VERSION.SDK_INT>=27){setShowWhenLocked(true);setTurnScreenOn(true);}
            else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED|WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
            // This activity can remain above the keyguard after a relock.
            // Never put a personal title into this lock-screen-capable window.
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            screen=DueReminderScreen.make(this,reminder,true);
            screen.setOnDismissListener(d->{if(!isFinishing())finish();});
            screen.show();
            if(screen.getWindow()!=null)screen.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT);
        }catch(RuntimeException ignored){finish();}
    }
    @Override protected void onResume(){
        super.onResume();
        if(screen==null)return;
        try(ReminderStore store=new ReminderStore(this)){
            var current=store.get(activeId);
            if(current==null||current.rev()!=activeRevision||!AlarmMode.awaiting(this,current))finish();
        }catch(RuntimeException ex){finish();}
    }
    private void closeScreen(){
        if(screen!=null){screen.setOnDismissListener(null);screen.dismiss();screen=null;}
    }
    @Override protected void onDestroy(){
        if(accountPrefs!=null)accountPrefs.unregisterOnSharedPreferenceChangeListener(listener);
        closeScreen();super.onDestroy();
    }
}
