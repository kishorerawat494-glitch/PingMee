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
    private static final Set<String> FIELDS=Set.of("title","due_date","due_time","timezone","repeat_rule","priority","category","language","notes","announcement_text");
    private static final Set<String> MISSING=Set.of("title","date","time","target","intent","timezone");
    private static final Pattern SEPARATOR=Pattern.compile("(?iu)\\s*(?:;|(?<![\\p{L}\\p{N}])(?:and then|then|phir|फिर)(?![\\p{L}\\p{N}]))\\s*");
    private static final Pattern INTENT=Pattern.compile("(?iu)^(?:(?:please|hey|bhai|भाई)\\s*[,!]?\\s+)*(?:remind me(?: to)?|set (?:a )?reminder(?: to| for)?|yaad dilana|याद दिलाना|напомни(?:те)?(?: мне)?)(?![\\p{L}\\p{N}])");
    private static final Pattern UNSAFE_SPEECH=Pattern.compile("(?iu)[\"“”‘’\\n\\r?]|(?<![\\p{L}\\p{N}])(?:example|suppose|don.t|do not|cancel|delete|pretend|maybe|if|mat karna|मत करना|शायद|अगर|जैसे)(?![\\p{L}\\p{N}])");

    private static final String SPOKEN_AMPM="a\\.?m\\.?|p\\.?m\\.?|ए\\s*एम|पी\\s*एम";
    private static final String SPOKEN_HOUR="\\p{Nd}{1,2}|एक|दो|तीन|चार|पाँच|पांच|छह|सात|आठ|नौ|दस|ग्यारह|बारह";
    private static final String SPOKEN_CLOCK="(?<hour>"+SPOKEN_HOUR+")(?<minute>:\\p{Nd}{2})?\\s*(?<period>"+SPOKEN_AMPM+")";
    private static final Pattern GENERIC_ALARM=Pattern.compile("(?iu)^(?:please\\s+)?(?:set (?:an? )?alarm (?:for|at) "+SPOKEN_CLOCK+
        "[.!]?|(?<hindiClock>(?:"+SPOKEN_HOUR+")(?::\\p{Nd}{2})?\\s*(?:"+SPOKEN_AMPM+"))\\s+(?:का|के लिए)\\s+(?:अलार्म|alarm)\\s+(?:लगा(?:\\s+दो|ओ)?|सेट(?:अप)?\\s+करो|set(?:up)?\\s+karo)[.!।]?)$");
    private static final Pattern CLOCK_WORDS=Pattern.compile("(?iu)(?<![\\p{L}\\p{M}\\p{N}])"+SPOKEN_CLOCK+"(?![\\p{L}\\p{M}\\p{N}])");
    // If the title left after parsing contains calendar language, don't infer an omitted date.
    private static final Pattern DATE_OR_TIMING_IN_TITLE=Pattern.compile("(?iu)(?<![\\p{L}\\p{M}\\p{N}])(?:mon(?:day)?|tue(?:sday)?|wed(?:nesday)?|thu(?:rsday)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?|jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:tember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?|tonight|midnight|noon|next|this|not|never|and|or|first|last|another|prevent|avoid|stop|mat|नहीं|मत|और|या|न|weekends?|week|month|year|later|after|before|yesterday|at|on|tom|tmrw|सोमवार|मंगलवार|बुधवार|गुरुवार|शुक्रवार|शनिवार|रविवार|अगले?|पिछले?|परसों|हफ्ते|हफ़्ते|सप्ताह|महीने?|साल|तारीख़?|बाद|पहले|रात|सुबह|शाम|somvaar|somvar|mangalvar|budhvar|guruvar|shukravar|shanivar|ravivar|agle|hafte|mahine|baad|pehle|понедельник|вторник|сред[ау]|четверг|пятниц[ау]|суббот[ау]|воскресенье|недел[яю]|месяц|следующ\\p{L}*|после|до|вчера)(?![\\p{L}\\p{M}\\p{N}])");
    private static final List<String> HINDI_HOURS=List.of("एक","दो","तीन","चार","पाँच","छह","सात","आठ","नौ","दस","ग्यारह","बारह");

    public record Task(String title,LocalDate date,LocalTime time,ZoneId zone,long due,
                       String repeat,String priority,String category,String language,String notes,String announcementText) {
        public Task(String title,LocalDate date,LocalTime time,ZoneId zone,long due,String repeat,String priority,String category,String language,String notes){
            this(title,date,time,zone,due,repeat,priority,category,language,notes,"");
        }
        public ReminderWireRules.Announcement announcement(){
            return announcementText.isEmpty()?ReminderWireRules.Announcement.empty():new ReminderWireRules.Announcement(language,announcementText);
        }
    }
    public record Clarification(String question,List<String> fields,String language) {}
    public record Change(String action,String titleQuery,LocalDate date,LocalTime time,String updatedTitle,ReminderWireRules.Announcement updatedAnnouncement) {}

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
        return tasksForVoice(args,ownerZone,now,"",null);
    }

    public static List<Task> tasksForVoice(JSONObject args,ZoneId ownerZone,Instant now,String utterance,ZonedDateTime heardAt) {
        return tasksForVoice(args,ownerZone,now,utterance,heardAt,false);
    }
    public static List<Task> tasksForVoice(JSONObject args,ZoneId ownerZone,Instant now,String utterance,ZonedDateTime heardAt,boolean guest) {
        keys(args,Set.of("tasks"));
        JSONArray input=args.optJSONArray("tasks");
        if(input==null||input.length()<1||input.length()>6)throw bad();
        List<Evidence> sensed=heardAt!=null&&ownerZone.equals(heardAt.getZone())?evidence(utterance,heardAt):List.of();
        List<Task> out=new ArrayList<>();Set<String> seen=new HashSet<>();
        for(int i=0;i<input.length();i++){
            JSONObject t=input.optJSONObject(i);keys(t,FIELDS);
            String title=string(t,"title",120,false), notes=string(t,"notes",1000,true);
            if(!ownerZone.getId().equals(string(t,"timezone",96,false)))throw bad();
            LocalDate d=date(string(t,"due_date",10,false));LocalTime at=time(string(t,"due_time",5,false));
            String category=allowed(t,"category",CATEGORIES),priority=allowed(t,"priority",PRIORITIES);
            String repeat=allowed(t,"repeat_rule",REPEATS),language=language(t);
            String spoken=t.has("announcement_text")?string(t,"announcement_text",480,false):"";
            if(!spoken.isEmpty()){
                var a=new ReminderWireRules.Announcement(language,spoken);
                language=a.language();spoken=a.text();
            }
            Evidence local=sensed.size()==input.length()?sensed.get(i):null;
            if(local!=null&&local.inferredDate&&local.matches(title,at,repeat,priority,notes))d=local.day;
            long due=resolve(d,at,ownerZone,now);
            if(!seen.add(ReminderOrder.key(due,title,category))&&!guest)throw bad();
            out.add(new Task(title,d,at,ownerZone,due,repeat,priority,category,language,notes,spoken));
        }
        return Collections.unmodifiableList(out);
    }
    public static void requireAnnouncements(List<Task> tasks){
        if(tasks.stream().anyMatch(t->t.announcementText().isEmpty()))throw bad();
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
        keys(args,Set.of("action","target_query","updated_due_date","updated_due_time","updated_title","updated_language","updated_announcement_text"));
        String action=allowed(args,"action",Set.of("update","cancel","complete")),query=string(args,"target_query",120,false);
        String day=optional(args,"updated_due_date",10),clock=optional(args,"updated_due_time",5),title=optional(args,"updated_title",120);
        boolean announcement=args.has("updated_language")||args.has("updated_announcement_text");
        if("update".equals(action)==(day.isEmpty()&&clock.isEmpty()&&title.isEmpty()&&!announcement))throw bad();
        var spoken=announcement?new ReminderWireRules.Announcement(string(args,"updated_language",56,false),string(args,"updated_announcement_text",480,false)):null;
        return new Change(action,query,day.isEmpty()?null:date(day),clock.isEmpty()?null:time(clock),title,spoken);
    }
    public static String comparable(String text){
        return Normalizer.normalize(text,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
            .replaceAll("[^\\p{L}\\p{M}\\p{N}]+"," ").trim();
    }
    private record Evidence(String title,LocalDate day,LocalTime time,boolean inferredDate,boolean genericAlarm){
        boolean matches(String proposedTitle,LocalTime proposedTime,String repeat,String priority,String notes){
            String t=comparable(proposedTitle);
            boolean exact=genericAlarm?Set.of("alarm","अलार्म").contains(t):comparable(title).equals(t);
            return exact&&time.equals(proposedTime)&&"Once".equals(repeat)&&notes.isEmpty()&&"Normal".equals(priority);
        }
    }

    private static String clockDigits(String token){
        var ascii=new StringBuilder();
        token.codePoints().forEach(c->{
            int digit=Character.digit(c,10);
            if(digit>=0)ascii.append((char)('0'+digit));else ascii.appendCodePoint(c);
        });
        return ascii.toString();
    }

    private static String normalizeClock(String input){
        var m=CLOCK_WORDS.matcher(input);
        var normalized=new StringBuffer();
        while(m.find()){
            String hour=clockDigits(m.group("hour"));
            int h=HINDI_HOURS.indexOf(hour.replace("पांच","पाँच"));
            if(h>=0)hour=Integer.toString(h+1);
            String minute=m.group("minute");
            String period=comparable(m.group("period")).replace(" ","");
            String clock=hour+(minute==null?"":clockDigits(minute))+(period.startsWith("p")||period.startsWith("पी")?" pm":" am");
            m.appendReplacement(normalized,java.util.regex.Matcher.quoteReplacement(clock));
        }
        return m.appendTail(normalized).toString();
    }

    private static final Pattern EXPLICIT_REGIONAL=Pattern.compile(
        "(?iu)^(?:recuérdame|rappelle[- ]moi|erinnere mich|lembrar|ذكّرني|ذكرني|напомни|提醒我|リマインドして|알려 줘|याद दिलाना|आठवण करून दे|நினைவூட்டு|గుర్తు చేయి|মনে করিয়ে দাও|યાદ અપાવ|ನೆನಪಿಸು|ഓർമ്മിപ്പിക്കൂ|ਯਾਦ ਕਰਵਾ)\\s*[:：]\\s*([^;；]{1,120})[;；]\\s*([0-9]{4}-[0-9]{2}-[0-9]{2})[ T]([0-9]{2}:[0-9]{2})[.!।。]?$");
    private static final Pattern REGIONAL_CLOCK=Pattern.compile(
        "(?iu)^(?:recuérdame|rappelle[- ]moi de|erinnere mich daran|lembre-me de|ذكّرني|ذكرني|напомни(?: мне)?|提醒我|リマインドして|알려 줘|याद दिलाना|आठवण करून दे|நினைவூட்டு|గుర్తు చేయి|মনে করিয়ে দাও|યાદ અપાવ|ನೆನಪಿಸು|ഓർമ്മിപ്പിക്കൂ|ਯਾਦ ਕਰਵਾ)\\s+(.{2,120}?)\\s+(?:a las|à|um|às|الساعة|в|在|সময়|बजे|க்கு|కు)\\s*(\\p{Nd}{2}:\\p{Nd}{2})[.!।。]?$");
    private static final Pattern REGIONAL_AMBIGUOUS=Pattern.compile(
        "(?iu)(?:^|\\s)(?:si|mañana|hoy|ayer|lundi|mardi|demain|aujourd'hui|hier|wenn|morgen|heute|gestern|amanhã|hoje|завтра|сегодня|если|आज|कल|उद्या|நாளை|రేపు|আগামীকাল|明天|今天|أمس|غدا|اليوم)(?:\\s|$)");
    private static List<Evidence> evidence(String transcript,ZonedDateTime heardAt){
        if(transcript==null||heardAt==null||transcript.length()>2400||UNSAFE_SPEECH.matcher(transcript).find())return List.of();
        var regional=EXPLICIT_REGIONAL.matcher(transcript.strip());
        if(regional.matches()){
            try{
                LocalDate day=date(regional.group(2));LocalTime at=time(regional.group(3));
                resolve(day,at,heardAt.getZone(),heardAt.toInstant());
                return List.of(new Evidence(regional.group(1),day,at,false,false));
            }catch(IllegalArgumentException|DateTimeException invalid){return List.of();}
        }
        var regionalClock=REGIONAL_CLOCK.matcher(transcript.strip());
        if(regionalClock.matches()&&!REGIONAL_AMBIGUOUS.matcher(regionalClock.group(1)).find()
            &&!regionalClock.group(1).codePoints().anyMatch(Character::isDigit)){
            try{
                LocalTime at=time(clockDigits(regionalClock.group(2)));
                if(at.getHour()==0||at.getHour()>12){
                    LocalDate day=heardAt.toLocalDate();
                    if(!at.isAfter(heardAt.toLocalTime()))day=day.plusDays(1);
                    resolve(day,at,heardAt.getZone(),heardAt.toInstant());
                    return List.of(new Evidence(regionalClock.group(1),day,at,true,false));
                }
            }catch(IllegalArgumentException|DateTimeException invalid){return List.of();}
        }
        var alarm=GENERIC_ALARM.matcher(transcript.strip());
        boolean generic=alarm.matches();
        String input=transcript.strip();
        if(generic){
            String clock=alarm.group("hindiClock");
            if(clock==null)clock=alarm.group("hour")+(alarm.group("minute")==null?"":alarm.group("minute"))+" "+alarm.group("period");
            input="set a reminder for alarm at "+clock;
        }
        if(!INTENT.matcher(input).find())return List.of();
        List<Evidence> out=new ArrayList<>();
        for(String piece:SEPARATOR.split(input,-1)){
            var p=SmartPlanner.analyse(normalizeClock(piece),heardAt);
            if("reminder".equals(p.kind)&&p.direct&&p.day!=null&&p.time!=null){
                out.add(new Evidence(p.title,p.day,p.time,false,generic));continue;
            }
            if(!"manual".equals(p.kind)||p.day!=null||p.time==null||p.title.length()<3||
                DATE_OR_TIMING_IN_TITLE.matcher(p.title).find()||p.title.codePoints().anyMatch(Character::isDigit))return List.of();
            // Only use this narrow rule when the speech contained one independently clear clock.
            // A known but explicitly named day remains on the normal validation/review path.
            var day=heardAt.toLocalDate();
            if(!p.time.isAfter(heardAt.toLocalTime()))day=day.plusDays(1);
            if(heardAt.getZone().getRules().getValidOffsets(day.atTime(p.time)).size()!=1)return List.of();
            out.add(new Evidence(p.title,day,p.time,true,generic));
        }
        return out;
    }

    /** A model proposal is not authorization. Use device-side evidence before bypassing review. */
    public static boolean grounded(List<Task> tasks,String transcript,ZonedDateTime heardAt){
        var sensed=evidence(transcript,heardAt);
        if(sensed.size()!=tasks.size())return false;
        for(int i=0;i<tasks.size();i++){
            Task t=tasks.get(i);Evidence local=sensed.get(i);
            if(!t.zone.equals(heardAt.getZone())||!t.date.equals(local.day)||
                !local.matches(t.title,t.time,t.repeat,t.priority,t.notes))return false;
        }
        return true;
    }
}
