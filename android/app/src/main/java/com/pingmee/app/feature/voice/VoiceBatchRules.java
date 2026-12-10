package com.pingmee.app.feature.voice;
import java.util.Locale;
import java.util.List;
import com.pingmee.app.feature.reminder.model.ReminderOrder;
/** Shared validation for the voice-to-storage contract. Unknown values fail closed. */
public final class VoiceBatchRules {
    private VoiceBatchRules() {}
    public static String repeat(String raw) {
        return switch(raw==null?"":raw){case "", "none"->"Once";case "daily"->"Daily";case "weekly"->"Weekly";case "monthly"->"Monthly";case "yearly"->"Yearly";default->throw new IllegalArgumentException("Unsupported repeat");};
    }
    public static String priority(String raw) {
        return switch(raw==null?"":raw){case "", "medium"->"Normal";case "low"->"Low";case "high"->"High";case "urgent"->"Urgent";default->throw new IllegalArgumentException("Unsupported priority");};
    }
    public static void validateStorage(java.util.List<String> titles,java.util.List<Long> times,java.util.List<String> notes,String zone,java.util.List<String> repeats,java.util.List<String> priorities,long now){
        validateStorage(titles,times,notes,zone,repeats,priorities,
            titles==null?null:java.util.Collections.nCopies(titles.size(),"Personal"),now);
    }
    public static void validateStorage(List<String> titles,List<Long> times,List<String> notes,String zone,List<String> repeats,List<String> priorities,List<String> categories,long now){
        if(titles==null||times==null||notes==null||repeats==null||priorities==null||categories==null)throw new IllegalArgumentException("Missing batch");
        int n=titles.size();if(n<2||n>20||n!=times.size()||n!=notes.size()||n!=repeats.size()||n!=priorities.size()||n!=categories.size())throw new IllegalArgumentException("Invalid batch size");
        java.time.ZoneId.of(zone);
        java.util.HashSet<String> keys=new java.util.HashSet<>();
        for(int i=0;i<n;i++){
            String title=titles.get(i),note=notes.get(i);Long due=times.get(i);
            if(title==null||title.isBlank()||title.length()>120||note==null||note.length()>1000||due==null||due<=now||!java.util.List.of("Once","Daily","Weekly","Monthly","Yearly").contains(repeats.get(i))||!java.util.List.of("Normal","Low","High","Urgent").contains(priorities.get(i)))throw new IllegalArgumentException("Invalid reminder row");
            if(!keys.add(ReminderOrder.key(due,title,categories.get(i))))throw new IllegalArgumentException("Duplicate reminder");
        }
    }
    public static String key(long due,String title){return due+"|"+title.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+"," ");}
}
