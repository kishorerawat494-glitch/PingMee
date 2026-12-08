package com.pingmee.app.feature.reminder.alarm;

import com.pingmee.app.feature.reminder.data.ReminderStore;
import android.content.*;

public final class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i) {
        String action=i.getAction();
        try(ReminderStore db=new ReminderStore(c)) {
            if(Intent.ACTION_BOOT_COMPLETED.equals(action)||Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                ||Intent.ACTION_TIME_CHANGED.equals(action)||Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                ||"android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED".equals(action)) { AlertEngine.reconcile(c,db); return; }
            ReminderStore.Reminder r=db.get(i.getLongExtra("id",-1));
            if(r==null||r.rev()!=i.getIntExtra("rev",-1)||r.state().equals("done"))return;
            if(AlarmMode.REMIND_AGAIN.equals(action)){
                long now=System.currentTimeMillis();
                if(!AlarmMode.awaiting(c,r))return;
                if(AlarmMode.isEarly(c,r,now)){AlarmMode.rearm(c,r,now);return;}
                if(AlertEngine.allowedFor(c,r))try{AlertEngine.notify(c,r);}catch(SecurityException ignored){}
                return;
            }
            if(AlertEngine.FIRE.equals(action)&&r.state().equals("notified")&&!r.repeat.equals("Once")){
                long next=AlertEngine.nextAfter(r,r.due()), now=System.currentTimeMillis();
                if(next>now+1000L){AlertEngine.scheduleAt(c,r,next);return;}
                if(next<now-300_000L){AlertEngine.advance(c,db,r);return;}
                AlertEngine.skipToRepeat(c,db,r,next);return;
            }
            if(AlertEngine.FIRE.equals(action)&&r.state().equals("pending")){
                android.util.Log.d("PingMeeAlerts","Android delivered reminder broadcast");
                AlertDiagnostics.record(c,"fired",r.due());
                if(System.currentTimeMillis()+1000L<r.due()){AlertEngine.schedule(c,r);return;}
                if(AlertEngine.allowedFor(c,r)){
                    if(db.transition(r,"notified"))try{
                        if(!r.eventType.isEmpty()&&!r.repeat.equals("Once")){
                            ReminderStore.Reminder emitted=db.get(r.id());
                            if(emitted!=null&&emitted.rev()==r.rev()&&AlertEngine.advance(c,db,emitted))AlertEngine.notify(c,r);
                        }else {
                            AlertEngine.notify(c,r);
                            if(!r.repeat.equals("Once"))AlertEngine.scheduleAt(c,r,AlertEngine.nextAfter(r,r.due()));
                        }
                    }
                    catch(SecurityException ignored){
                        ReminderStore.Reminder failed=db.get(r.id());
                        if(failed!=null&&failed.rev()==r.rev())db.transition(failed,"missed");
                    }
                }else {
                    AlertDiagnostics.record(c,"blocked",r.due());
                    if(r.repeat.equals("Once"))db.transition(r,"missed");
                    else AlertEngine.advance(c,db,r);
                }
            }else if(r.state().equals("notified")&&AlertEngine.DONE.equals(action)){
                AlertEngine.advance(c,db,r);
            }else if(r.state().equals("notified")&&AlertEngine.SNOOZE.equals(action)){
                if(db.setNext(r,r.title(),System.currentTimeMillis()+AlertEngine.SNOOZE_MS,r.repeat,r.anchor,r.zone,r.priority)){
                    AlertEngine.clear(c,r.id());AlertEngine.schedule(c,db.get(r.id()));
                }
            }
        }
    }
}
