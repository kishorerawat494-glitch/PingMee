package com.pingmee.app.feature.voice;

import com.pingmee.app.feature.reminder.data.SmartPlanner;
import com.pingmee.app.feature.reminder.model.ReminderOrder;
import com.pingmee.app.feature.reminder.model.ReminderWireRules;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.Normalizer;
import java.time.*;
import java.util.*;
import java.util.regex.Pattern;

/** Wire validation and independent speech evidence; never writes application state. */
public final class StructuredVoicePlan {
    private StructuredVoicePlan() {}
    private static final Set<String> REPEATS=Set.of("Once","Daily","Weekly","Monthly","Yearly");
    private static final Set<String> PRIORITIES=new java.util.HashSet<>(ReminderWireRules.PRIORITIES);
    private static final Set<String> CATEGORIES=Set.of("Personal","Work","Health","Study","Bills","Other");
    private static final Set<String> FIELDS=Set.of("title","due_date","due_time","timezone","repeat_rule","priority","category","language","notes");
    private static final Set<String> MISSING=Set.of("title","date","time","target","intent","timezone");
    private static final Pattern SEPARATOR=Pattern.compile("(?iu)\\s*(?:;|(?<![\\p{L}\\p{N}])(?:and then|then|phir|फिर)(?![\\p{L}\\p{N}]))\\s*");
    private static final Pattern INTENT=Pattern.compile("(?iu)^(?:(?:please|hey|bhai|भाई)\\s*[,!]?\\s+)*(?:remind me(?: to)?|set (?:a )?reminder(?: to| for)?|yaad dilana|याद दिलाना|напомни(?:те)?(?: мне)?)(?![\\p{L}\\p{N}])");
    private static final Pattern UNSAFE_SPEECH=Pattern.compile("(?iu)[\"“”‘’\\n\\r?]|(?<![\\p{L}\\p{N}])(?:example|suppose|don.t|do not|cancel|delete|pretend|maybe|if|mat karna|मत करना|शायद|अगर|जैसे)(?![\\p{L}\\p{N}])");

    public record Task(String title,LocalDate date,LocalTime time,ZoneId zone,long due,
                       String repeat,String priority,String category,String language,String notes) {}
    public record Clarification(String question,List<String> fields,String language) {}
    public record Change(String action,String titleQuery,LocalDate date,LocalTime time,String updatedTitle) {}

    private static void keys(JSONObject o,Set<String> allowed) {
        if(o==null)throw bad();
        for(Iterator<String> it=o.keys();it.hasNext();)if(!allowed.contains(it.next()))throw bad();
    }
    private static IllegalArgumentException bad(){return new IllegalArgumentException("Invalid structured voice arguments");}
    private static String string(JSONObject o,String key,int limit,boolean empty) {
        Object v=o.opt(key);
        if(!(v instanceof String s)||s.length()>limit||(!empty&&s.isBlank())||
                s.codePoints().anyMatch(c->Character.isISOControl(c)||c>=0x202A&&c<=0x202E||c>=0x2066&&c<=0x2069))throw bad();
        return s.strip();
    }
    private static String optional(JSONObject o,String key,int limit){
        return o.has(key)?string(o,key,limit,false):"";
    }
    private static String language(JSONObject o){
        String tag=string(o,"language",56,false);
        if(!tag.matches("[A-Za-z]{2,8}(?:-[A-Za-z0-9]{1,8}){0,7}"))throw bad();
        return tag;
    }
    private static String allowed(JSONObject o,String key,Set<String> values){
        String s=string(o,key,40,false);if(!values.contains(s))throw bad();return s;
    }
    private static LocalDate date(String s){
        if(!s.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))throw bad();
        return LocalDate.parse(s);
    }
    private static LocalTime time(String s){
        if(!s.matches("[0-9]{2}:[0-9]{2}"))throw bad();
        return LocalTime.parse(s);
    }
    public static long resolve(LocalDate date,LocalTime time,ZoneId zone,Instant now){
        LocalDateTime local=date.atTime(time);
        List<ZoneOffset> offsets=zone.getRules().getValidOffsets(local);
        if(offsets.size()!=1)throw bad(); // DST gap or repeated wall time, never guess.
        long millis=local.toInstant(offsets.get(0)).toEpochMilli();
        if(millis<=now.toEpochMilli()||millis>253402300799999L)throw bad();
        return millis;
    }
    public static List<Task> tasks(JSONObject args,ZoneId ownerZone,Instant now) {
        keys(args,Set.of("tasks"));
        JSONArray input=args.optJSONArray("tasks");
        if(input==null||input.length()<1||input.length()>6)throw bad();
        List<Task> out=new ArrayList<>();Set<String> seen=new HashSet<>();
        for(int i=0;i<input.length();i++){
            JSONObject t=input.optJSONObject(i);keys(t,FIELDS);
            String title=string(t,"title",120,false), notes=string(t,"notes",1000,true);
            if(!ownerZone.getId().equals(string(t,"timezone",96,false)))throw bad();
            LocalDate d=date(string(t,"due_date",10,false));LocalTime at=time(string(t,"due_time",5,false));
            long due=resolve(d,at,ownerZone,now);
            String category=allowed(t,"category",CATEGORIES),priority=allowed(t,"priority",PRIORITIES);
            if(!seen.add(ReminderOrder.key(due,title,category)))throw bad();
            out.add(new Task(title,d,at,ownerZone,due,allowed(t,"repeat_rule",REPEATS),
                    priority,category,language(t),notes));
        }
        return Collections.unmodifiableList(out);
    }
    public static Clarification clarification(JSONObject args){
        keys(args,Set.of("question","missing_fields","language"));
        JSONArray f=args.optJSONArray("missing_fields");
        if(f==null||f.length()<1||f.length()>MISSING.size())throw bad();
        List<String> fields=new ArrayList<>();
        for(int i=0;i<f.length();i++)if(f.opt(i) instanceof String x&&MISSING.contains(x)&&!fields.contains(x))fields.add(x);else throw bad();
        return new Clarification(string(args,"question",240,false),Collections.unmodifiableList(fields),language(args));
    }
    public static Change change(JSONObject args){
        keys(args,Set.of("action","target_query","updated_due_date","updated_due_time","updated_title"));
        String action=allowed(args,"action",Set.of("update","cancel","complete")),query=string(args,"target_query",120,false);
        String day=optional(args,"updated_due_date",10),clock=optional(args,"updated_due_time",5),title=optional(args,"updated_title",120);
        if("update".equals(action)==(day.isEmpty()&&clock.isEmpty()&&title.isEmpty()))throw bad();
        return new Change(action,query,day.isEmpty()?null:date(day),clock.isEmpty()?null:time(clock),title);
    }
    public static String comparable(String text){
        return Normalizer.normalize(text,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
            .replaceAll("[^\\p{L}\\p{M}\\p{N}]+"," ").trim();
    }
    /** A model proposal is not authorization. Use device-side evidence before bypassing review. */
    public static boolean grounded(List<Task> tasks,String transcript,ZonedDateTime heardAt){
        if(transcript==null||transcript.length()>2400||!INTENT.matcher(transcript.strip()).find()||
            UNSAFE_SPEECH.matcher(transcript).find())return false;
        String[] pieces=SEPARATOR.split(transcript.strip(),-1);
        if(pieces.length!=tasks.size())return false;
        for(int i=0;i<pieces.length;i++){
            Task t=tasks.get(i);
            SmartPlanner.Result p=SmartPlanner.analyse(pieces[i],heardAt);
            if(!"reminder".equals(p.kind)||!p.direct||!t.date.equals(p.day)||!t.time.equals(p.time)||
                !comparable(t.title).equals(comparable(p.title))||!"Once".equals(t.repeat)||!t.notes.isEmpty()||
                !"Normal".equals(t.priority))return false;
        }
        return true;
    }
}
