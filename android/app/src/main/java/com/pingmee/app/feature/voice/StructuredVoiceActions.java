package com.pingmee.app.feature.voice;

import android.content.Context;
import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.reminder.alarm.AlertEngine;
import com.pingmee.app.feature.reminder.alarm.AlarmMode;
import com.pingmee.app.feature.reminder.data.PersonalAlarmMetadata;
import com.pingmee.app.feature.reminder.data.ReminderStore;
import com.pingmee.app.feature.reminder.model.ReminderOrder;
import com.pingmee.app.feature.reminder.model.ReminderWireRules;
import java.time.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** A bound session may only commit its own personal reminders. No WebView inputs. */
public final class StructuredVoiceActions {
    private final Context app;
    private final AuthGateway auth;
    private final String owner, binding;
    private final ZoneId zone;
    public record Saved(long id,String title,LocalDate day,LocalTime clock,ZoneId zone,String alarmStatus,String alarmDelivery) {
        public String date(){return day.toString();}
        public String time(){return clock.toString();}
        public String timezone(){return zone.getId();}
    }
    public record ChangePreview(StructuredVoicePlan.Change command,long id,int revision,String priorTitle,
                                String newTitle,long due,ZoneId zone,boolean repeating) {}

    public StructuredVoiceActions(Context context,AuthGateway auth,String owner,String binding,ZoneId zone) {
        this.app=context.getApplicationContext();this.auth=auth;this.owner=owner;this.binding=binding;this.zone=zone;
    }
    private boolean current(BooleanSupplier active){return active.getAsBoolean()&&auth.localActionCurrent(owner,binding);}
    private static final Object GUEST_SAVE_LOCK=new Object();
    public record SaveOutcome(List<Saved> rows,int blocked) {}
    public List<Saved> save(List<StructuredVoicePlan.Task> tasks,BooleanSupplier active) {
        try{return saveWithLimit(tasks,active).rows();}
        catch(java.io.IOException failure){throw new IllegalStateException("Guest Speak unavailable",failure);}
    }
    public SaveOutcome saveWithLimit(List<StructuredVoicePlan.Task> tasks,BooleanSupplier active) throws java.io.IOException {
        if(!"guest".equals(owner))return new SaveOutcome(saveVerified(tasks,active),0);
        synchronized(GUEST_SAVE_LOCK){
            try(ReminderStore store=new ReminderStore(app,owner,binding)){
                if(tasks.isEmpty()||tasks.size()>6||!current(active)||!zone.equals(ZoneId.systemDefault()))throw changed();
                if(store.guestSpeakRemaining()==0)return new SaveOutcome(List.of(),tasks.size());
                var client=new GuestSpeakClient(auth,auth.sessionBinding());
                reconcileGuest(store,client);
                String op=UUID.randomUUID().toString();
                int requested=Math.min(5,tasks.size());
                store.beginGuestSpeakOperation(op,requested);
                ReminderStore.GuestCommit committed;
                int granted;
                try{
                    granted=client.reserve(op,requested);
                    var alarms=tasks.stream().map(t->new PersonalAlarmMetadata(true,!t.announcementText().isEmpty(),false,true,0,0))
                        .collect(java.util.stream.Collectors.toList());
                    committed=store.addGuestSpeakBatch(op,granted,tasks,alarms,()->current(active));
                }catch(Exception failure){
                    if(auth.localActionCurrent(owner,binding))try{store.abandonGuestSpeakOperation(op);}catch(RuntimeException ignored){}
                    throw failure;
                }
                var result=new ArrayList<Saved>();
                for(long id:committed.ids()){
                    var row=store.get(id);
                    if(row==null)continue;
                    var local=Instant.ofEpochMilli(row.due()).atZone(zone);
                    result.add(scheduleSaved(store,id,row.title(),local.toLocalDate(),local.toLocalTime()));
                }
                // A failed settlement never undoes a real local save; its journal entry
                // remains pending and is retried with the same operation on next Speak entry.
                if(auth.localActionCurrent(owner,binding))try{
                    if(granted>0)client.settle(op,committed.ids().size());
                    store.acknowledgeGuestSpeakSettlement(op);
                }catch(Exception pending){/* durable retry on next guest connection */}
                return new SaveOutcome(List.copyOf(result),committed.blocked());
            }catch(java.io.IOException exact){throw exact;}
             catch(RuntimeException exact){throw exact;}
             catch(Exception invalid){throw new java.io.IOException("Guest Speak unavailable",invalid);}
        }
    }
    void reconcileGuestBeforeSession(LiveTokenRequest request)throws Exception{
        synchronized(GUEST_SAVE_LOCK){
            try(ReminderStore store=new ReminderStore(app,owner,binding)){
                if(store.guestSpeakSettlements().isEmpty())return;
                request.check();
                var client=new GuestSpeakClient(auth,auth.sessionBinding());
                client.connect(request);
                reconcileGuest(store,client);
            }
        }
    }
    private static void reconcileGuest(ReminderStore store,GuestSpeakClient client)throws Exception{
        for(var op:store.guestSpeakSettlements()){
            int count=op.committed();
            if(count<0){store.abandonGuestSpeakOperation(op.operationId());count=0;}
            // Reserve again with the same operation in case its first response was lost.
            int granted=client.reserve(op.operationId(),op.requested());
            if(count>0||granted>0)client.settle(op.operationId(),count);
            store.acknowledgeGuestSpeakSettlement(op.operationId());
        }
    }
    private Saved scheduleSaved(ReminderStore store,long id,String title,LocalDate day,LocalTime at){
        String alarm=auth.localActionCurrent(owner,binding)?AlertEngine.schedule(app,store.get(id)):"unverified";
        boolean exactAllowed=true;
        if("inexact".equals(alarm))try{exactAllowed=AlertEngine.exact(app);}catch(RuntimeException ignored){}
        return new Saved(id,title,day,at,zone,alarm,VoiceToolReceipt.alarmDelivery(alarm,exactAllowed));
    }
    private List<Saved> saveVerified(List<StructuredVoicePlan.Task> tasks,BooleanSupplier active) {
        if(tasks.isEmpty()||tasks.size()>6||!current(active)||!zone.equals(ZoneId.systemDefault()))throw changed();
        for(var t:tasks)if(!zone.equals(t.zone())||StructuredVoicePlan.resolve(t.date(),t.time(),zone,Instant.now())!=t.due())throw changed();
        List<Long> ids;
        try(ReminderStore store=new ReminderStore(app,owner,binding)){
            var alarms=tasks.stream().map(t->new PersonalAlarmMetadata(true,!t.announcementText().isEmpty(),false,true,0,0))
                .collect(java.util.stream.Collectors.toList());
            if(tasks.size()==1){
                var t=tasks.get(0);
                ids=List.of(store.addAssistantReminder(owner,t.title(),t.due(),t.due(),t.repeat(),zone.getId(),
                    t.priority(),t.category(),"",0,t.notes(),alarms.get(0),t.announcement(),()->current(active)));
            }else{
                ids=store.addVoiceBatch(owner,tasks.stream().map(StructuredVoicePlan.Task::title).collect(java.util.stream.Collectors.toList()),
                    tasks.stream().map(StructuredVoicePlan.Task::due).collect(java.util.stream.Collectors.toList()),tasks.stream().map(StructuredVoicePlan.Task::notes).collect(java.util.stream.Collectors.toList()),
                    zone.getId(),tasks.stream().map(StructuredVoicePlan.Task::repeat).collect(java.util.stream.Collectors.toList()),tasks.stream().map(StructuredVoicePlan.Task::priority).collect(java.util.stream.Collectors.toList()),
                    alarms,tasks.stream().map(StructuredVoicePlan.Task::category).collect(java.util.stream.Collectors.toList()),
                    tasks.stream().map(StructuredVoicePlan.Task::announcement).collect(java.util.stream.Collectors.toList()),()->current(active));
            }
            List<Saved> result=new ArrayList<>();
            for(int i=0;i<ids.size();i++){
                var t=tasks.get(i);long id=ids.get(i);
                result.add(scheduleSaved(store,id,t.title(),t.date(),t.time()));
            }
            return Collections.unmodifiableList(result);
        }
    }
    private static IllegalStateException changed(){return new IllegalStateException("Account or voice session changed.");}
    public ChangePreview preview(StructuredVoicePlan.Change c,BooleanSupplier active){
        if("guest".equals(owner)||!current(active))throw changed();
        try(ReminderStore store=new ReminderStore(app,owner,binding)){
            var matches=store.voiceSnapshot(owner).stream().filter(r->r.eventType.isEmpty()&&!"done".equals(r.state())&&
                StructuredVoicePlan.comparable(r.title()).equals(StructuredVoicePlan.comparable(c.titleQuery()))).collect(java.util.stream.Collectors.toList());
            if(matches.size()!=1)return null;
            var row=matches.get(0);boolean moving=c.date()!=null||c.time()!=null;
            ZoneId localZone=moving?zone:ReminderWireRules.storedZone(row.zone);
            ZonedDateTime before=Instant.ofEpochMilli(row.due()).atZone(localZone);
            long due=moving?StructuredVoicePlan.resolve(c.date()==null?before.toLocalDate():c.date(),c.time()==null?before.toLocalTime():c.time(),localZone,Instant.now()):row.due();
            return new ChangePreview(c,row.id(),row.rev(),row.title(),c.updatedTitle().isEmpty()?row.title():c.updatedTitle(),due,localZone,!"Once".equals(row.repeat));
        }
    }
    /** Call only from a native, explicit user approval button showing the exact target and operation. */
    public record ChangeResult(String alarmStatus) {}
    public ChangeResult applyApproved(ChangePreview p,BooleanSupplier active){
        if("guest".equals(owner)||!current(active))return null;
        try(ReminderStore store=new ReminderStore(app,owner,binding)){
            var row=store.get(p.id());
            if(row==null||row.rev()!=p.revision()||"done".equals(row.state())||!row.eventType.isEmpty()||!current(active))return null;
            long now=System.currentTimeMillis();String action=p.command().action();
            if("update".equals(action)){
                if(p.due()<=now)return null;
                var key=ReminderOrder.key(p.due(),p.newTitle(),row.category);
                if(store.voiceSnapshot(owner).stream().anyMatch(r->r.id()!=row.id()&&!"done".equals(r.state())&&key.equals(ReminderOrder.key(r.due(),r.title(),r.category))))return null;
                if(!current(active)||!store.editWithSpeech(row,p.newTitle(),p.due(),p.due()==row.due()?row.anchor:p.due(),row.repeat,
                    p.zone().getId(),ReminderWireRules.storedPriority(row.priority),row.category,row.eventType,row.advanceDays,row.notes,p.command().updatedAnnouncement()))return null;
            }else if("complete".equals(action)){
                long next="Once".equals(row.repeat)?row.due():AlertEngine.nextAfter(row,Math.max(now,row.due()));
                if(!store.completeExplicit(row,binding,next,now))return null;
            }else if("cancel".equals(action)){
                if(!store.delete(row))return null;
                AlarmMode.select(app,row.id(),false);
            }else return null;
            AlertEngine.clear(app,row.id());
            String alarm=null;
            if("update".equals(action)||"complete".equals(action)&&!"Once".equals(row.repeat))alarm=AlertEngine.schedule(app,store.get(row.id()));
            return new ChangeResult(alarm);
        }
    }
    public boolean undo(List<Saved> saved,BooleanSupplier active){
        if(!current(active)||saved.isEmpty())return false;
        try(ReminderStore store=new ReminderStore(app,owner,binding)){
            var ids=saved.stream().map(Saved::id).collect(java.util.stream.Collectors.toList());
            if(!store.deleteVoiceBatch(owner,ids,()->current(active)))return false;
            for(long id:ids){AlarmMode.select(app,id,false);AlertEngine.clear(app,id);}return true;
        }
    }
}
