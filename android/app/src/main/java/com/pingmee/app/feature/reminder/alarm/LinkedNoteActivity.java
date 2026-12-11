package com.pingmee.app.feature.reminder.alarm;

import android.app.Activity;
import android.app.KeyguardManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.WindowManager;
import com.pingmee.app.R;
import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.reminder.data.ReminderNoteLinks;
import com.pingmee.app.feature.reminder.data.ReminderStore;
import com.pingmee.app.ui.AppLocale;

/** Private content behind the OS unlock gate. Never displayed above keyguard. */
public final class LinkedNoteActivity extends Activity {
    private SharedPreferences account;
    private final SharedPreferences.OnSharedPreferenceChangeListener changed=(p,key)->{
        if("account".equals(key)||"profile-binding".equals(key))runOnUiThread(this::finish);
    };

    static PendingIntent action(Context context,ReminderStore.Reminder r){
        AuthGateway auth=new AuthGateway(context);
        try{
            String lease=auth.utilitySessionLeaseV3();
            if(ReminderNoteLinks.resolve(context,r.owner,lease,r.id(),r.rev())==null)return null;
            Intent i=new Intent(context,LinkedNoteActivity.class).setData(new Uri.Builder().scheme("pingmee-note").authority("reminder")
                .appendPath(r.owner).appendPath(Long.toString(r.id())).appendPath(Integer.toString(r.rev())).appendPath(lease).build());
            i.putExtra("owner",r.owner).putExtra("binding",lease).putExtra("id",r.id()).putExtra("rev",r.rev());
            return PendingIntent.getActivity(context,0,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        }finally{auth.close();}
    }

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        account=getSharedPreferences("remindai-account",MODE_PRIVATE);
        account.registerOnSharedPreferenceChangeListener(changed);
    }
    @Override protected void onResume(){
        super.onResume();
        KeyguardManager guard=getSystemService(KeyguardManager.class);
        if(guard==null||guard.isKeyguardLocked()||guard.isDeviceLocked()){finish();return;}
        Intent i=getIntent();
        if(i==null){finish();return;}
        String note=ReminderNoteLinks.resolve(this,i.getStringExtra("owner"),i.getStringExtra("binding"),
            i.getLongExtra("id",-1),i.getIntExtra("rev",-1));
        if(note==null){finish();return;}
        Context localized=AppLocale.context(this);
        var dialog=new android.app.AlertDialog.Builder(this)
            .setTitle(localized.getString(R.string.pm_linked_note))
            .setMessage(note).setPositiveButton(localized.getString(R.string.pm_close),(d,w)->finish())
            .setOnDismissListener(d->finish()).create();
        if(dialog.getWindow()!=null)dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
    }
    @Override protected void onStop(){super.onStop();finish();}
    @Override protected void onDestroy(){
        if(account!=null)account.unregisterOnSharedPreferenceChangeListener(changed);
        super.onDestroy();
    }
}
