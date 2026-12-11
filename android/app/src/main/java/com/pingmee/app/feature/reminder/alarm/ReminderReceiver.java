package com.pingmee.app.feature.reminder.alarm;

import com.pingmee.app.feature.reminder.data.ReminderStore;
import com.pingmee.app.feature.widget.WidgetLifecycle;
import android.content.*;

public final class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i) {
        String action=i.getAction();
        if (AlarmReconciliationBroadcast.matches(action)) {
            Context app=c.getApplicationContext();
            AlarmReconciliationBroadcast.dispatch(goAsync(), () -> {
                try(ReminderStore db=new ReminderStore(app)) {
                    AlertEngine.reconcileAfterSystemEvent(app,db);
                }
                WidgetLifecycle.invalidate(app);
                WidgetLifecycle.refreshFromStoreNow(app);
            });
            return;
        }
        try(ReminderStore db=new ReminderStore(c)) {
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
                boolean once="Once".equals(r.repeat);
                if(db.completeExplicit(r,i.getStringExtra("ws08_binding"),next,now))
                    AlertEngine.applyCommittedAlarmChange(c,db,r,r.rev()+1,next,once?"done":"pending",!once);
            }else if(r.state().equals("notified")&&AlertEngine.SNOOZE.equals(action)){
                long snooze=System.currentTimeMillis()+AlertEngine.SNOOZE_MS;
                if(db.snooze(r,snooze))AlertEngine.applyCommittedAlarmChange(c,db,r,r.rev()+1,snooze,"pending",true);
            }
        }
    }
    private static boolean deliver(Context c,ReminderStore db,ReminderStore.Reminder r,boolean fullScreenSlot){
        if(AlertEngine.allowedFor(c,r)){
            if(db.transition(r,"notified"))try{
                boolean used=AlertEngine.post(c,r,fullScreenSlot);
                if(!r.repeat.equals("Once")){
                    var emitted=db.get(r.id());
                    if(emitted!=null&&emitted.rev()==r.rev()&&"notified".equals(emitted.state()))
                        AlertEngine.scheduleAt(c,emitted,AlertEngine.nextAfter(emitted,emitted.due()));
                }
                return used;
            }catch(SecurityException denied){AlertEngine.deliveryFailed(c,db,r);}
        }else {
            AlertDiagnostics.record(c,"blocked",r.due());
            if(r.repeat.equals("Once")){
                if(db.transition(r,"missed"))AlertEngine.applyCommittedAlarmChange(c,db,r,r.rev(),r.due(),"missed",false);
            }else AlertEngine.advance(c,db,r);
        }
        return false;
    }

}
