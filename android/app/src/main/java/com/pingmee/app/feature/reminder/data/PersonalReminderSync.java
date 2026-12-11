package com.pingmee.app.feature.reminder.data;

import com.pingmee.app.feature.auth.AuthGateway;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;

/** Candidate bounded V4 receipt-backed outbox sender. Do not schedule until the coordinated backend/restore gate passes. */
public final class PersonalReminderSync {
    private PersonalReminderSync(){}
    public record Result(int acknowledged,boolean retry,boolean conflict){}
    /** Call only after coordinated migration/worker/alarm gates. No automatic scheduling. */
    public static PersonalReminderRestore.Result restore(AuthGateway auth,ReminderStore store,BooleanSupplier cancelled)throws Exception{
        if(cancelled.getAsBoolean())return new PersonalReminderRestore.Result(false,0,0);
        AuthGateway.PersonalSyncSession session=auth.personalSyncSessionV4();
        if(session==null)return new PersonalReminderRestore.Result(false,0,0);
        String owner=session.owner();
        BooleanSupplier current=()->!cancelled.getAsBoolean()&&auth.personalSyncCurrentV4(session)&&owner.equals(store.currentOwner());
        return PersonalReminderRestore.restore(store,owner,current,after->auth.readPersonalTaskSnapshotV4(session,after));
    }
    public static Result drain(AuthGateway auth,ReminderStore store,BooleanSupplier cancelled)throws Exception{
        if(cancelled.getAsBoolean())return new Result(0,false,false);
        AuthGateway.PersonalSyncSession session=auth.personalSyncSessionV4();
        if(session==null)return new Result(0,true,false);
        return drain(auth,store,session,cancelled);
    }
    public static Result drain(AuthGateway auth,ReminderStore store,AuthGateway.PersonalSyncSession session,BooleanSupplier cancelled)throws Exception{
        if(session==null||cancelled.getAsBoolean())return new Result(0,false,false);
        String owner=session.owner();
        BooleanSupplier current=()->!cancelled.getAsBoolean()&&auth.personalSyncCurrentV4(session)&&owner.equals(store.currentOwner());
        if(!current.getAsBoolean())return new Result(0,false,false);
        PersonalReminderOutbox queue=new PersonalReminderOutbox(store,owner,current);
        int sent=0;boolean conflict=false;
        for(int i=0;i<40&&current.getAsBoolean();i++){
            PersonalReminderOutbox.Mutation m=queue.next(System.currentTimeMillis());
            if(m==null)return new Result(sent,queue.hasRetryableWork(),conflict); // ready work may be delayed by backoff
            JSONObject response;
            try{response=auth.writePersonalTaskReceiptV4(session,m.id(),m.revision(),m.mutation(),m.operation(),m.task());}
            catch(Exception failure){if(current.getAsBoolean())queue.fail(m,false,System.currentTimeMillis());return new Result(sent,true,conflict);}
            if(!current.getAsBoolean())return new Result(sent,false,conflict);
            if(Boolean.TRUE.equals(response.opt("ok"))){
                // A legacy RPC may accept extra JSON keys without storing them.
                // Do not acknowledge/remove the local queue entry without a field-level receipt.
                if(m.task()!=null&&m.task().has("announcement_text")&&!announcementConfirmed(m.task(),response)){
                    queue.fail(m,false,System.currentTimeMillis());
                    return new Result(sent,true,conflict);
                }
                Object revision=response.opt("revision");
                if(!(revision instanceof Integer||revision instanceof Long)||!queue.acknowledge(m,((Number)revision).longValue())){
                    queue.fail(m,true,System.currentTimeMillis());conflict=true;continue;
                }
                sent++;
            }else{
                boolean blocked=Boolean.TRUE.equals(response.opt("conflict"))||Boolean.TRUE.equals(response.opt("missing"));
                queue.fail(m,blocked,System.currentTimeMillis());conflict|=blocked;
                if(!blocked)return new Result(sent,true,conflict);
            }
        }
        return new Result(sent,queue.hasRetryableWork(),conflict);
    }
    static boolean announcementConfirmed(JSONObject task,JSONObject response){
        var stored=response.optJSONObject("announcement_stored");
        return stored!=null&&task.optString("language").equals(stored.opt("language"))&&
            task.optString("announcement_text").equals(stored.opt("announcement_text"));
    }
}
