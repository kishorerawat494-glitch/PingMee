package com.pingmee.app.feature.reminder.data;
import java.util.*;
/** Pure protocol guard, testable without Android. No partial page may be committed. */
final class PersonalReminderPageGuard {
    private String token,after;
    private int rows,pages;
    private boolean complete,invalid;
    String cursor(){return after;}
    boolean complete(){return complete&&!invalid;}
    boolean accept(String snapshot,List<String> ids,boolean finalPage,String next){
        if(invalid||complete||++pages>201||snapshot==null||!snapshot.matches("[0-9a-f]{64}")||(token!=null&&!token.equals(snapshot))||ids==null||ids.size()>100||rows+ids.size()>20000)return reject();
        String previous=after;
        for(String id:ids){
            try{if(id==null||!UUID.fromString(id).toString().equals(id)||(previous!=null&&id.compareTo(previous)<=0))return reject();}catch(IllegalArgumentException e){return reject();}
            previous=id;
        }
        if(finalPage?next!=null:(ids.isEmpty()||!Objects.equals(previous,next)))return reject();
        token=snapshot;after=previous;rows+=ids.size();complete=finalPage;return true;
    }
    private boolean reject(){invalid=true;return false;}
}
