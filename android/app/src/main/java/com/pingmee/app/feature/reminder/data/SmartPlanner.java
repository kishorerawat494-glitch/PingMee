package com.pingmee.app.feature.reminder.data;

import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.regex.*;

/** Offline planner. No external service or transcript log. */
public final class SmartPlanner {
    /** Order-independent fingerprint of the exact schedule read by the UI. No private titles or transcript are included. */
    public static String scheduleVersion(Collection<String> rows){
        List<String> sorted=new ArrayList<>(rows);Collections.sort(sorted);
        try{
            java.security.MessageDigest digest=java.security.MessageDigest.getInstance("SHA-256");
            for(String row:sorted){byte[] bytes=row.getBytes(java.nio.charset.StandardCharsets.UTF_8);digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array());digest.update(bytes);}
            StringBuilder result=new StringBuilder(64);for(byte v:digest.digest())result.append(String.format(Locale.ROOT,"%02x",v&255));return result.toString();
        }catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    public static boolean sameSchedule(String expected,String actual){return expected!=null&&expected.matches("[0-9a-f]{64}")&&expected.equals(actual);}
    public static final class Result {
        public final String kind, title, question;
        public final LocalDate day;
        public final List<LocalTime> choices;
        public final LocalTime time;
        public final List<String> steps;
        public final boolean direct;
        Result(String k,String t,String q,LocalDate d,List<LocalTime> c,LocalTime l,List<String> s,boolean auto) {
            kind=k;title=t;question=q;day=d;choices=c;time=l;steps=s;direct=auto;
        }
    }
    private static final String LEFT="(?<![\\p{L}\\p{N}])", RIGHT="(?![\\p{L}\\p{N}])";
    private static final String TODAY="today|aaj|आज|сегодня", TOMORROW="tomorrow|kal|कल|завтра";
    private static final String MORNING="subah|savera|morning|सुबह|утром|утра", EVENING="shaam|sham|evening|raat|night|शाम|रात|вечером|вечера|ночью|ночи", NOON="dopahar|afternoon|दोपहर|днём|днем|дня";
    private static final String BAJE="baj[eé]|बजे|час(?:а|ов)?";
    private static final Pattern DAY=words(TODAY+"|"+TOMORROW+"|day after tomorrow|parso|परसों|послезавтра");
    private static final Pattern REL=Pattern.compile(LEFT+"(?:in\\s+(\\d{1,3})\\s+(minutes?|mins?|hours?|hrs?)|(\\d{1,3})\\s*(minute|min|ghante|ghanta|मिनट|घंटे|घंटा)\\s*(?:baad|bad|में|बाद))"+RIGHT,Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
    private static final Pattern DATE=Pattern.compile("(?<!\\d)\\d{4}-\\d{2}-\\d{2}(?!\\d)");
    private static final Pattern CLOCK=Pattern.compile(LEFT+"(?:(?:at|в)\\s+)?(?:(?<pre>"+MORNING+"|"+EVENING+"|"+NOON+")\\s+)?(?<hour>\\d{1,2})(?::(?<min>\\d{2}))?\\s*(?<post>a\\.?m\\.?|p\\.?m\\.?|"+BAJE+")?(?:\\s+(?<rpost>утром|утра|вечером|вечера|ночью|ночи|днём|днем|дня))?"+RIGHT,Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
    private static Pattern words(String p){return Pattern.compile(LEFT+"(?:"+p+")"+RIGHT,Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);}
    private static boolean has(String s,String p){return words(p).matcher(s).find();}
    private static String clean(String q){return q.trim().replaceAll("\\s+"," ");}
    private static String normalize(String s){StringBuilder b=new StringBuilder();for(int i=0;i<s.length();i++){char c=s.charAt(i);int x=Character.digit(c,10);b.append(x<0?c:(char)('0'+x));}return b.toString();}
    private static String title(String q){
        String t=clean(clean(q).replaceFirst("(?iu)^(?:(?:bhai|hey|please|okay|भाई|प्लीज़|प्लीज|пожалуйста)(?![\\p{L}\\p{N}])\\s*[,!:]?\\s*)+","")
            .replaceFirst("(?iu)^(?:remind me(?: to(?![A-Za-z]))?|set(?: a)? reminder(?: (?:to|for)(?![A-Za-z]))?|yaad dilana|याद दिलाना|напомни(?:те)?(?: мне)?|поставь напоминание)\\s*[:,]?\\s*","")
            .replaceFirst("(?iu)^to\\s+","").replaceFirst("^[,;:\\- ]+","").replaceFirst("[,;:!?.\\- ]+$","")
            .replaceFirst("(?i)(?:\\s+(?:please|pls|bhai|प्लीज़|प्लीज|भाई))+$",""));
        // Keep the action and its object. Drop a sentence ending only when the action is still explicit.
        if(has(t,"call|phone|pay|book|revise|check|submit|send|buy|repeat|कॉल|फोन|फ़ोन|जमा|भेजना"))
            t=clean(t.replaceFirst("(?i)\\s+(?:karna\\s+h(?:ai|ain)|करना\\s+है)$",""));
        return t.length()>120?t.substring(0,120):t;
    }
    private static String russianNumbers(String raw){
        String[] numbers={"один","два","три","четыре","пять","шесть","семь","восемь","девять","десять","одиннадцать","двенадцать"};
        for(int i=0;i<numbers.length;i++)
            raw=raw.replaceAll("(?iu)"+LEFT+"в\\s+"+numbers[i]+RIGHT, "в "+(i+1));
        return raw;
    }
    public static Result analyse(String input,ZonedDateTime now) {
        String raw=russianNumbers(normalize(clean(input)));String lower=raw.toLowerCase(Locale.ROOT);
        boolean oneLine=input.indexOf('\n')<0&&input.indexOf('\r')<0;
        if(raw.isEmpty()||raw.length()>2000)return new Result("message","","Enter an instruction of up to 2,000 characters.",null,Collections.emptyList(),null,Collections.emptyList(),false);
        if(has(lower,"show|list|dikhao|बताओ|दिखाओ|покажи|список") && has(lower,"tasks?|schedule|reminders?|काम|टास्क|रिमाइंडर|задачи|дела|напоминания") && !has(lower,"remind|yaad|याद")) {
            boolean week=has(lower,"week|hafte|hafta|हफ्ते|सप्ताह|неделя|неделю");
            return new Result(week?"week":"today","","",null,Collections.emptyList(),null,Collections.emptyList(),false);
        }
        if(has(lower,"don't|do not|cancel|delete|remove|mat karna|mat lagana|मत करना|रद्द|हटाओ|не напоминай|не надо|отмени"))
            return new Result("message","","Open the reminder in Tasks to edit or delete it.",null,Collections.emptyList(),null,Collections.emptyList(),false);
        if(has(lower,"how|why|what|kaise|kyun|कैसे|क्यों") && !has(lower,"plan|checklist|planning|योजना"))
            return new Result("message","","I can help with reminders and checklists.",null,Collections.emptyList(),null,Collections.emptyList(),false);
        if(has(lower,"plan|planning|checklist|roadmap|steps|तैयारी|प्लान|योजना|चेकलिस्ट")||raw.indexOf(';')>=0||has(lower,"then|phir|फिर")){
            List<String> tasks=new ArrayList<>();
            for(String p:raw.split("(?i)\\s*;\\s*|"+LEFT+"(?:and then|then|phir|फिर)"+RIGHT)){
                String x=title(p);if(!x.isEmpty())tasks.add(x);
            }
            if(tasks.size()<2){
                tasks.clear();String goal=title(raw);
                String target=title(raw.replaceFirst("(?iu)^(?:bhai[, ]+)?(?:plan|planning|checklist|steps|प्लान|योजना)\\s*(?:for|my|to|की)?\\s*[:,]?\\s*",""));
                if(!target.isEmpty())goal=target;
                if(goal.isEmpty()||has(lower,"plan|checklist|steps")&&goal.length()<3)
                    return new Result("message","","What goal should I plan? Try: “Plan my SSC maths revision”.",null,Collections.emptyList(),null,Collections.emptyList(),false);
                if(has(lower,"revision|study|exam|ssc|test|padhai|पढ़ाई|परीक्षा")){
                    tasks.add("List the topics and mark weak areas");
                    tasks.add("Revise one weak topic with worked examples");
                    tasks.add("Do a timed practice set");
                    tasks.add("Review wrong answers and pick the next topic");
                }else if(has(lower,"travel|trip|journey|safar|यात्रा|सफर")){
                    tasks.add("Confirm dates, route and budget");
                    tasks.add("Arrange transport and stay");
                    tasks.add("Make a packing and document checklist");
                    tasks.add("Check departure time and plan when to leave");
                }else if(has(lower,"birthday|party|event|जन्मदिन|पार्टी")){
                    tasks.add("Confirm date, time and budget");
                    tasks.add("Make a guest list and send invitations yourself");
                    tasks.add("Arrange venue, food and supplies");
                    tasks.add("Review the final checklist before the event");
                }else{
                    return new Result("message","","Enter steps separated by semicolons, or use Tools → Make a plan.",null,Collections.emptyList(),null,Collections.emptyList(),false);
                }
                return new Result("plan",goal,"Review the checklist.",null,Collections.emptyList(),null,tasks,false);
            }
            return new Result("plan","Your task plan","Review the checklist.",null,Collections.emptyList(),null,tasks.subList(0,Math.min(tasks.size(),10)),false);
        }
        if(has(lower,"every|daily|weekly|repeat|roz|har din|रोज़|रोज|हर दिन"))
            return new Result("manual",title(raw),"Choose the repeat rule in the reminder form.",null,Collections.emptyList(),null,Collections.emptyList(),false);
        LocalDate day=null;
        boolean mixed=false;
        String work=raw;
        Matcher date=DATE.matcher(work);
        if(date.find()){
            try{day=LocalDate.parse(date.group());}catch(DateTimeException ex){return new Result("message","","That date is not valid.",null,Collections.emptyList(),null,Collections.emptyList(),false);}
            work=work.substring(0,date.start())+" "+work.substring(date.end());
            if(DATE.matcher(work).find())mixed=true;
        }
        Matcher rel=REL.matcher(work);
        if(rel.find()&&day==null&&!DAY.matcher(work).find()){
            int amount=Integer.parseInt(rel.group(1)!=null?rel.group(1):rel.group(3));String unit=rel.group(2)!=null?rel.group(2):rel.group(4);
            if(amount<1)return new Result("message","","Use a delay greater than zero.",null,Collections.emptyList(),null,Collections.emptyList(),false);
            boolean hr=has(unit,"hours?|hrs?|ghante|ghanta|घंटे|घंटा");
            ZonedDateTime due=(hr?now.plusHours(amount):now.plusMinutes(amount));
            if(due.getSecond()>0||due.getNano()>0)due=due.plusMinutes(1);
            String t=title(work.substring(0,rel.start())+" "+work.substring(rel.end()));
            return new Result("reminder",t,"",due.toLocalDate(),Collections.emptyList(),due.toLocalTime().withSecond(0).withNano(0),Collections.emptyList(),oneLine&&isClear(raw,t)&&REL.matcher(work.substring(rel.end())).find()==false);
        }
        boolean today=has(lower,TODAY), tomorrow=has(lower,TOMORROW), after=has(lower,"day after tomorrow|parso|परसों|послезавтра");
        if(after&&lower.contains("day after tomorrow"))tomorrow=false;
        if((today?1:0)+(tomorrow?1:0)+(after?1:0)>1||day!=null&&(today||tomorrow||after))mixed=true;
        if(day==null&&!mixed){if(today)day=now.toLocalDate();else if(tomorrow)day=now.toLocalDate().plusDays(1);else if(after)day=now.toLocalDate().plusDays(2);}
        if(mixed)return new Result("manual",title(raw),"This mentions more than one date. Pick the intended date.",null,Collections.emptyList(),null,Collections.emptyList(),false);
        Matcher c=CLOCK.matcher(work);LocalTime when=null;List<LocalTime> choices=Collections.emptyList();int hits=0;
        String before=work;
        while(c.find()){
            String pre=c.group("pre"), post=c.group("post"), minute=c.group("min"), russian=c.group("rpost");
            if(pre==null&&post==null&&minute==null&&russian==null&&!c.group().trim().toLowerCase(Locale.ROOT).matches("(?s)^(at|в)\\s+.*"))continue;
            int hour=Integer.parseInt(c.group("hour")),min=minute==null?0:Integer.parseInt(minute);
            if(hour>23||min>59)return new Result("message","","That time is not valid.",null,Collections.emptyList(),null,Collections.emptyList(),false);
            boolean am=post!=null&&post.toLowerCase(Locale.ROOT).startsWith("a")||pre!=null&&has(pre,MORNING)||russian!=null&&has(russian,MORNING);
            boolean pm=post!=null&&post.toLowerCase(Locale.ROOT).startsWith("p")||pre!=null&&has(pre,EVENING+"|"+NOON)||russian!=null&&has(russian,EVENING+"|"+NOON);
            if(am&&pm||(am||pm)&&(hour==0||hour>12))return new Result("manual",title(raw),"Those times conflict. Choose one.",day,Collections.emptyList(),null,Collections.emptyList(),false);
            hits++;
            if(am||pm)when=LocalTime.of(hour%12+(pm?12:0),min);
            else if(hour==0||hour>12)when=LocalTime.of(hour,min);
            else choices=Arrays.asList(LocalTime.of(hour%12,min),LocalTime.of(hour%12+12,min));
            before=work.substring(0,c.start())+" "+work.substring(c.end());
        }
        if(hits>1)return new Result("manual",title(raw),"This mentions more than one time. Choose a time.",day,Collections.emptyList(),null,Collections.emptyList(),false);
        before=before.replaceAll("(?iu)"+LEFT+"(?:day after tomorrow|"+TODAY+"|"+TOMORROW+"|parso|परसों|послезавтра)"+RIGHT," ");
        String t=title(before);
        if(!choices.isEmpty())return new Result("clarify",t,"Subah ya shaam?",day,choices,null,Collections.emptyList(),day!=null&&oneLine&&isClear(raw,t));
        if(when==null||day==null||t.isEmpty())return new Result("manual",t.isEmpty()?title(raw):t,"Confirm the task, date and time.",day,Collections.emptyList(),when,Collections.emptyList(),false);
        return new Result("reminder",t,"",day,Collections.emptyList(),when,Collections.emptyList(),oneLine&&isClear(raw,t));
    }
    private static boolean isClear(String q,String t){
        // Never auto-save a quoted example, a tentative suggestion, or multiple actions.
        return !t.isEmpty()&&t.length()>=3&&!has(q.toLowerCase(Locale.ROOT),"maybe|perhaps|example|if|shayad|agar|शायद|अगर|and|aur|और|может быть|возможно|если|пример")
            &&!q.matches("(?s).*[?\\n;\"“”].*");
    }
}
