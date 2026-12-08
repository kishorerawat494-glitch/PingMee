package com.pingmee.app.feature.reminder.alarm;


import com.pingmee.app.feature.reminder.data.ReminderStore;
import android.app.Activity;
import android.app.Dialog;
import android.app.KeyguardManager;
import android.os.Build;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.WindowManager;

public final class AlarmReminderActivity extends Activity {
    private Dialog screen;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        try(ReminderStore store=new ReminderStore(this)){
            var reminder=store.get(getIntent().getLongExtra("id",-1));
            if(reminder==null||reminder.rev()!=getIntent().getIntExtra("rev",-1)||!AlarmMode.awaiting(this,reminder)){
                finish();return;
            }
            if(Build.VERSION.SDK_INT>=27){setShowWhenLocked(true);setTurnScreenOn(true);}
            else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED|WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
            // Do not reveal reminder titles before the device is unlocked.
            boolean locked=getSystemService(KeyguardManager.class).isDeviceLocked();
            screen=DueReminderScreen.make(this,reminder,locked);
            screen.setOnDismissListener(d->{if(!isFinishing())finish();});
            screen.show();
            if(screen.getWindow()!=null)screen.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT);
        }catch(RuntimeException ignored){finish();}
    }
    @Override protected void onDestroy(){
        if(screen!=null){screen.setOnDismissListener(null);screen.dismiss();screen=null;}
        super.onDestroy();
    }
}
