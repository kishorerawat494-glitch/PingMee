package com.pingmee.app.feature.reminder.alarm;

import com.pingmee.app.feature.reminder.data.ReminderStore;
import android.content.*;

public final class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i) {
        String action=i.getAction();
        try(ReminderStore db=new ReminderStore(c)) {
            if(Intent.ACTION_BOOT_COMPLETED.equals(action)||Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                ||Intent.ACTION_TIME_CHANGED.equals(action)||Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                ||"android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED".equals(action)) { AlertEngine.reconcile(c,db); com.pingmee.app.feature.widget.WidgetLifecycle.invalidate(c); final PendingResult result=goAsync();com.pingmee.app.feature.widget.WidgetLifecycle.refreshFromStore(c,()->{if(result!=null)result.finish();});return; }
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
                if(!r.eventType.isEmpty()){deliver(c,db,r,true);return;}
                // Android may dispatch same-time broadcasts in either order. Drain only this
                // owner's exact pending slot so the health task gets first claim on the pop-up.
                final long due=r.due();
                final long trigger=r.id();
                final String owner=r.owner;
                var sameSlot=new java.util.ArrayList<ReminderStore.Reminder>();
                for(var task:db.all())if(owner.equals(task.owner)&&task.eventType.isEmpty()&&"pending".equals(task.state())&&task.due()==due) sameSlot.add(task);
                if(sameSlot.stream().noneMatch(task->task.id()==trigger))return;
                sameSlot.sort(java.util.Comparator.comparingInt((ReminderStore.Reminder task)->
                    com.pingmee.app.feature.reminder.model.ReminderOrder.rank(task.category,task.priority)).thenComparingLong(ReminderStore.Reminder::id));
                boolean free=true;
                for(var task:sameSlot)if(deliver(c,db,task,free))free=false;
            }else if(r.state().equals("notified")&&AlertEngine.DONE.equals(action)){
                long now=System.currentTimeMillis();long next="Once".equals(r.repeat)?r.due():AlertEngine.nextAfter(r,Math.max(r.due(),now));
                if(db.completeExplicit(r,i.getStringExtra("ws08_binding"),next,now)){AlertEngine.clear(c,r.id());if(!"Once".equals(r.repeat))AlertEngine.schedule(c,db.get(r.id()));}
            }else if(r.state().equals("notified")&&AlertEngine.SNOOZE.equals(action)){
                if(db.snooze(r,System.currentTimeMillis()+AlertEngine.SNOOZE_MS)){
                    AlertEngine.clear(c,r.id());AlertEngine.schedule(c,db.get(r.id()));
                }
            }
        }
    }
    private static boolean deliver(Context c,ReminderStore db,ReminderStore.Reminder r,boolean fullScreenSlot){
        if(AlertEngine.allowedFor(c,r)){
            if(db.transition(r,"notified"))try{
                if(!r.eventType.isEmpty()&&!r.repeat.equals("Once")){
                    var emitted=db.get(r.id());
                    if(emitted!=null&&emitted.rev()==r.rev()&&AlertEngine.advance(c,db,emitted))return AlertEngine.post(c,r,fullScreenSlot);
                }else {
                    boolean used=AlertEngine.post(c,r,fullScreenSlot);
                    if(!r.repeat.equals("Once"))AlertEngine.scheduleAt(c,r,AlertEngine.nextAfter(r,r.due()));
                    return used;
                }
            }catch(SecurityException denied){AlertEngine.deliveryFailed(c,db,r);}
        }else {
            AlertDiagnostics.record(c,"blocked",r.due());
            if(r.repeat.equals("Once")){
                if(db.transition(r,"missed"))AlertEngine.clear(c,r.id());
            }else AlertEngine.advance(c,db,r);
        }
        return false;
    }

}
