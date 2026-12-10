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
    public record Saved(long id,String title,LocalDate day,LocalTime clock,ZoneId zone,String alarmStatus) {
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
    public List<Saved> save(List<StructuredVoicePlan.Task> tasks,BooleanSupplier active) {
        if(tasks.isEmpty()||tasks.size()>6||!current(active)||!zone.equals(ZoneId.systemDefault()))throw changed();
        for(var t:tasks)if(!zone.equals(t.zone())||StructuredVoicePlan.resolve(t.date(),t.time(),zone,Instant.now())!=t.due())throw changed();
        List<Long> ids;
        try(ReminderStore store=new ReminderStore(app,owner,binding)){
            var alarms=new PersonalAlarmMetadata(true,false,false,true,0,0);
            if(tasks.size()==1){
                var t=tasks.get(0);
                ids=List.of(store.addAssistantReminder(owner,t.title(),t.due(),t.due(),t.repeat(),zone.getId(),
                    t.priority(),t.category(),"",0,t.notes(),alarms,()->current(active)));
            }else{
                ids=store.addVoiceBatch(owner,tasks.stream().map(StructuredVoicePlan.Task::title).collect(java.util.stream.Collectors.toList()),
                    tasks.stream().map(StructuredVoicePlan.Task::due).collect(java.util.stream.Collectors.toList()),tasks.stream().map(StructuredVoicePlan.Task::notes).collect(java.util.stream.Collectors.toList()),
                    zone.getId(),tasks.stream().map(StructuredVoicePlan.Task::repeat).collect(java.util.stream.Collectors.toList()),tasks.stream().map(StructuredVoicePlan.Task::priority).collect(java.util.stream.Collectors.toList()),
                    Collections.nCopies(tasks.size(),alarms),tasks.stream().map(StructuredVoicePlan.Task::category).collect(java.util.stream.Collectors.toList()),()->current(active));
            }
            List<Saved> result=new ArrayList<>();
            for(int i=0;i<ids.size();i++){
                var t=tasks.get(i);long id=ids.get(i);
                // Receipt reports local commit separately from Android scheduling.
                String alarm=auth.localActionCurrent(owner,binding)?AlertEngine.schedule(app,store.get(id)):"unverified";
                result.add(new Saved(id,t.title(),t.date(),t.time(),zone,alarm));
            }
            return Collections.unmodifiableList(result);
        }
    }
    private static IllegalStateException changed(){return new IllegalStateException("Account or voice session changed.");}
    public ChangePreview preview(StructuredVoicePlan.Change c,BooleanSupplier active){
        if(!current(active))throw changed();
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
    public boolean applyApproved(ChangePreview p,BooleanSupplier active){
        if(!current(active))return false;
        try(ReminderStore store=new ReminderStore(app,owner,binding)){
            var row=store.get(p.id());
            if(row==null||row.rev()!=p.revision()||"done".equals(row.state())||!row.eventType.isEmpty()||!current(active))return false;
            long now=System.currentTimeMillis();String action=p.command().action();
            if("update".equals(action)){
                if(p.due()<=now)return false;
                var key=ReminderOrder.key(p.due(),p.newTitle(),row.category);
                if(store.voiceSnapshot(owner).stream().anyMatch(r->r.id()!=row.id()&&!"done".equals(r.state())&&key.equals(ReminderOrder.key(r.due(),r.title(),r.category))))return false;
                if(!current(active)||!store.edit(row,p.newTitle(),p.due(),p.due()==row.due()?row.anchor:p.due(),row.repeat,
                    p.zone().getId(),ReminderWireRules.storedPriority(row.priority),row.category,row.eventType,row.advanceDays,row.notes))return false;
            }else if("complete".equals(action)){
                long next="Once".equals(row.repeat)?row.due():AlertEngine.nextAfter(row,Math.max(now,row.due()));
                if(!store.completeExplicit(row,binding,next,now))return false;
            }else if("cancel".equals(action)){
                if(!store.delete(row))return false;
                AlarmMode.select(app,row.id(),false);
            }else return false;
            AlertEngine.clear(app,row.id());
            if("update".equals(action)||"complete".equals(action)&&!"Once".equals(row.repeat))AlertEngine.schedule(app,store.get(row.id()));
            return true;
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
