package com.pingmee.app.feature.voice;

import java.time.*;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class VoiceDraft {
    public final String title;
    public final long due;
    private VoiceDraft(String title,long due){this.title=title;this.due=due;}
    private static final Pattern IN=Pattern.compile("(?:\\bin\\s+(\\d{1,4})\\s+minutes?\\b|(\\d{1,4})\\s*मिनट\\s*(?:में|बाद))",Pattern.CASE_INSENSITIVE);
    private static final Pattern CLOCK=Pattern.compile("(?<!\\d)(\\d{1,2})(?::(\\d{2}))?\\s*(a\\.?\\s*m\\.?|p\\.?\\s*m\\.?)?(?!\\d)",Pattern.CASE_INSENSITIVE);
    public static VoiceDraft parse(String transcript, ZonedDateTime now){
        String normalized=transcript;
        for(char ch='०';ch<='९';ch++)normalized=normalized.replace(ch,(char)('0'+ch-'०'));
        String lower=normalized.toLowerCase(Locale.ROOT);
        Matcher in=IN.matcher(lower);
        if(in.find()){
            long m=Long.parseLong(in.group(1)==null?in.group(2):in.group(1));
            if(m>0 && m<=10080)return proposed(normalized,in.start(),in.end(),now.plusMinutes(m).toInstant().toEpochMilli());
        }
        boolean tomorrow=lower.matches("(?s).*\\btomorrow\\b.*")||lower.contains("कल");
        boolean today=lower.matches("(?s).*\\btoday\\b.*")||lower.contains("आज");
        if(tomorrow!=today){
            Matcher c=CLOCK.matcher(lower);
            while(c.find()){
                String mark=c.group(3);
                if(c.group(2)==null&&mark==null)continue; // Never guess AM/PM for a bare hour.
                int h=Integer.parseInt(c.group(1)),m=c.group(2)==null?0:Integer.parseInt(c.group(2));
                if(mark!=null){
                    if(h<1||h>12)continue;
                    h=h%12+(mark.startsWith("p")?12:0);
                }
                if(h>23||m>59)continue;
                LocalDateTime local=now.toLocalDate().plusDays(tomorrow?1:0).atTime(h,m);
                java.util.List<ZoneOffset> opts=now.getZone().getRules().getValidOffsets(local);
                if(opts.size()!=1)continue;
                long ms=local.toInstant(opts.get(0)).toEpochMilli();
                if(ms>now.toInstant().toEpochMilli())return proposed(normalized,c.start(),c.end(),ms);
            }
        }
        return new VoiceDraft(transcript,0);
    }
    private static VoiceDraft proposed(String s,int from,int to,long due){
        String title=(s.substring(0,from)+" "+s.substring(to))
            .replaceAll("(?i)\\b(today|tomorrow|remind me to|remind me|at)\\b"," ")
            .replace("कल"," ").replace("आज"," ").replace("याद दिलाना"," ")
            .replaceAll("\\s+"," ").trim().replaceAll("^[,;: ]+|[,;: ]+$","");
        return new VoiceDraft(title.isEmpty()?s:title,due);
    }
}
