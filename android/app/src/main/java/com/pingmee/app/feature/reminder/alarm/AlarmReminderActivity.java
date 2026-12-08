package com.pingmee.app.feature.reminder.alarm;


import com.pingmee.app.feature.reminder.data.ReminderStore;
import android.app.Activity;
import android.app.Dialog;
import android.app.KeyguardManager;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.WindowManager;

public final class AlarmReminderActivity extends Activity {
    private Dialog screen;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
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
                if(screen==null)finish();
                return;
            }
            setIntent(intent);
            if(screen!=null&&screen.isShowing()&&activeId==reminder.id()&&activeRevision==reminder.rev())return;
            closeScreen();
            activeId=reminder.id();activeRevision=reminder.rev();
            if(Build.VERSION.SDK_INT>=27){setShowWhenLocked(true);setTurnScreenOn(true);}
            else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED|WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
            // Do not reveal reminder titles before the device is unlocked.
            KeyguardManager keyguard=getSystemService(KeyguardManager.class);
            boolean locked=keyguard.isKeyguardLocked()||keyguard.isDeviceLocked();
            screen=DueReminderScreen.make(this,reminder,locked);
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
        closeScreen();super.onDestroy();
    }
}
