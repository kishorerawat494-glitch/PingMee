package com.pingmee.app.feature.family.alarm;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.pingmee.app.R;

/** Lock-screen safe, family-only alarm surface. The notification remains the fallback. */
public final class FamilyAlarmActivity extends Activity {
    private Uri occurrence;
    @Override protected void onCreate(Bundle b){super.onCreate(b);
        if(Build.VERSION.SDK_INT>=27){setShowWhenLocked(true);setTurnScreenOn(true);}
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED|WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        show(getIntent());
    }
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);show(i);}
    @Override protected void onResume(){super.onResume();if(occurrence==null||!FamilyAlarmReceiver.validAlarm(this,occurrence))finish();}
    private void show(Intent i){occurrence=i==null?null:i.getData();if(!FamilyAlarmReceiver.validAlarm(this,occurrence)){finish();return;}
        LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);layout.setGravity(Gravity.CENTER);layout.setPadding(32,32,32,32);
        TextView title=new TextView(this);title.setText("Family reminder due");title.setTextSize(26);title.setTypeface(getResources().getFont(R.font.pingmee_fraunces_title));layout.addView(title);
        TextView note=new TextView(this);note.setText("Open PingMee after unlocking for reminder details.");note.setGravity(Gravity.CENTER);layout.addView(note);
        Button done=new Button(this);done.setText("Done");done.setEnabled(FamilyAlarmReceiver.canDone(this,occurrence));done.setOnClickListener(v->action(true));layout.addView(done);
        Button snooze=new Button(this);snooze.setText("Snooze 10 minutes");snooze.setOnClickListener(v->action(false));layout.addView(snooze);setContentView(layout);
    }
    private void action(boolean done){if(FamilyAlarmReceiver.act(this,occurrence,done))finish();else if(!FamilyAlarmReceiver.validAlarm(this,occurrence))finish();else android.widget.Toast.makeText(this,"Could not save action. Try again.",android.widget.Toast.LENGTH_SHORT).show();}
}
