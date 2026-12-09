package com.pingmee.app.feature.voice;

import java.time.*;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class VoiceDraft {
    public final String title;
    public final long due;
    private VoiceDraft(String title,long due){this.title=title;this.due=due;}
    private static final Pattern IN=Pattern.compile("(?:\\b(?:in|after)\\s+(\\d{1,4})\\s+(minutes?|mins?|hours?|hrs?)\\b|(\\d{1,4})\\s*(minutes?|mins?|ghante|ghanta|मिनट|घंटे|घंटा)\\s*(?:ke\\s+baad|के\\s+बाद|mein|me|baad|में|बाद))",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
    private static final Pattern CLOCK=Pattern.compile("(?<!\\d)(\\d{1,2})(?::(\\d{2}))?\\s*(a\\.?\\s*m\\.?|p\\.?\\s*m\\.?)?(?!\\d)",Pattern.CASE_INSENSITIVE);
    public static VoiceDraft parse(String transcript, ZonedDateTime now){
        if(transcript==null||transcript.isBlank()||transcript.length()>2000||now==null)return new VoiceDraft(transcript==null?"":transcript,0);
        String normalized=transcript;
        for(char ch='०';ch<='९';ch++)normalized=normalized.replace(ch,(char)('0'+ch-'०'));
        String lower=normalized.toLowerCase(Locale.ROOT);
        if(lower.matches("(?s).*\\b(?:yesterday|last night|last week|ago|beete kal|guzre kal)\\b.*")||lower.contains("बीते कल")||lower.contains("कल था"))return new VoiceDraft(transcript,0);
        // Do not reinterpret the tail of a negative/decimal/oversized duration.
        if(Pattern.compile("(?iu)(?<![\\p{L}\\p{N}])(?:[-+]\\s*\\d+|\\d+[.,]\\d+|\\d{5,})\\s*(?:minutes?|hours?|mins?|hrs?|ghante|ghanta|मिनट|घंटे|घंटा)").matcher(lower).find())return new VoiceDraft(transcript,0);
        // The web assistant resolves weekday/ISO dates. This conservative fallback must never
        // reinterpret a conflicting weekday, alternative date, or malformed clock as another slot.
        if(Pattern.compile("(?iu)(?<![\\p{L}\\p{M}])(?:day after tomorrow|parso|parson|परसों|परसो|next week|next month|monday|tuesday|wednesday|thursday|friday|saturday|sunday|सोमवार|मंगलवार|बुधवार|गुरुवार|शुक्रवार|शनिवार|रविवार)(?![\\p{L}\\p{M}])").matcher(lower).find()||Pattern.compile("(?<!\\d)\\d{1,4}[-/]\\d{1,2}(?:[-/]\\d{1,4})?(?!\\d)").matcher(lower).find())return new VoiceDraft(transcript,0);
        if(Pattern.compile("(?<!\\d)\\d{1,2}:\\d{1,2}:\\d{1,2}(?!\\d)|(?<!\\d)\\d{1,2}:\\d(?!\\d)|(?<!\\d)\\d{1,2}:\\d{3,}(?!\\d)").matcher(lower).find())return new VoiceDraft(transcript,0);
        if(Pattern.compile("(?iu)(?:\\b(?:in|after)\\s+\\d+\\s*(?:days?|weeks?)\\b|\\d+\\s*(?:din|hafte|hafta|दिन|हफ्ते|सप्ताह)\\s*(?:ke\\s+baad|के\\s+बाद|baad|बाद))").matcher(lower).find())return new VoiceDraft(transcript,0);
        Matcher in=IN.matcher(lower);
        if(in.find()){
            Matcher another=IN.matcher(lower); another.find(); if(another.find())return new VoiceDraft(transcript,0);
            long m=Long.parseLong(in.group(1)==null?in.group(3):in.group(1));
            String unit=(in.group(2)==null?in.group(4):in.group(2)).toLowerCase(Locale.ROOT);
            if(unit.startsWith("hour")||unit.startsWith("hr")||unit.startsWith("ghant")||unit.startsWith("घंट"))m*=60;
            if(lower.matches("(?s).*\\b(?:tomorrow|today|kal|aaj|parso)\\b.*")||Pattern.compile("(?<![\\p{L}\\p{M}])कल(?![\\p{L}\\p{M}])").matcher(lower).find()||Pattern.compile("(?<![\\p{L}\\p{M}])आज(?![\\p{L}\\p{M}])").matcher(lower).find()||lower.contains("परसों"))return new VoiceDraft(transcript,0);
            Matcher otherClock=CLOCK.matcher(lower.substring(0,in.start())+" "+lower.substring(in.end()));
            while(otherClock.find())if(otherClock.group(2)!=null||otherClock.group(3)!=null)return new VoiceDraft(transcript,0);
            if(m>0 && m<=10080)return proposed(normalized,in.start(),in.end(),now.plusMinutes(m).toInstant().toEpochMilli());
            return new VoiceDraft(transcript,0);
        }
        boolean tomorrow=lower.matches("(?s).*\\b(?:tomorrow|kal)\\b.*")||Pattern.compile("(?<![\\p{L}\\p{M}])कल(?![\\p{L}\\p{M}])").matcher(lower).find();
        boolean today=lower.matches("(?s).*\\b(?:today|aaj)\\b.*")||Pattern.compile("(?<![\\p{L}\\p{M}])आज(?![\\p{L}\\p{M}])").matcher(lower).find();
        if(tomorrow!=today){
            Matcher c=CLOCK.matcher(lower);
            long candidate=0;int from=-1,to=-1;
            while(c.find()){
                String mark=c.group(3);
                if(mark==null&&c.group(2)==null&&!lower.substring(0,c.start()).matches("(?s).*\\bat\\s*$")&&!lower.substring(c.end()).matches("(?s)^(?:baj(?:e|ey)\\b|बजे).*"))continue;
                boolean am=lower.matches("(?s).*\\b(?:subah|morning)\\b.*")||lower.contains("सुबह");
                boolean pm=lower.matches("(?s).*\\b(?:shaam|sham|evening|raat|night|dopahar)\\b.*")||lower.contains("शाम")||lower.contains("रात")||lower.contains("दोपहर");
                if(am&&pm)return new VoiceDraft(transcript,0);
                if(mark!=null&&((am&&mark.startsWith("p"))||(pm&&mark.startsWith("a"))))return new VoiceDraft(transcript,0);
                if(mark==null&&(am||pm))mark=am?"am":"pm";
                if(c.group(2)==null&&mark==null)continue; // Never guess AM/PM for a bare hour.
                int h=Integer.parseInt(c.group(1)),m=c.group(2)==null?0:Integer.parseInt(c.group(2));
                if(mark!=null){
                    if(h<1||h>12)return new VoiceDraft(transcript,0);
                    h=h%12+(mark.startsWith("p")?12:0);
                }
                if(h>23||m>59)return new VoiceDraft(transcript,0);
                if(mark==null&&h>=1&&h<=12&&!c.group(1).startsWith("0"))return new VoiceDraft(transcript,0);
                LocalDateTime local=now.toLocalDate().plusDays(tomorrow?1:0).atTime(h,m);
                java.util.List<ZoneOffset> opts=now.getZone().getRules().getValidOffsets(local);
                if(opts.size()!=1)return new VoiceDraft(transcript,0);
                long ms=local.toInstant(opts.get(0)).toEpochMilli();
                if(ms<=now.toInstant().toEpochMilli()||candidate!=0)return new VoiceDraft(transcript,0);candidate=ms;from=c.start();to=c.end();
            }
            if(candidate!=0)return proposed(normalized,from,to,candidate);
        }
        return new VoiceDraft(transcript,0);
    }
    private static VoiceDraft proposed(String s,int from,int to,long due){
        String title=(s.substring(0,from)+" "+s.substring(to))
            .replaceAll("(?i)\\b(today|tomorrow|kal|aaj|subah|morning|shaam|sham|evening|raat|night|dopahar|baje|bajey|remind me to|remind me|at)\\b"," ")
            .replace("कल"," ").replace("आज"," ").replace("सुबह"," ").replace("शाम"," ").replace("रात"," ").replace("दोपहर"," ").replace("बजे"," ").replace("याद दिलाना"," ")
            .replaceAll("\\s+"," ").trim().replaceAll("^[,;: ]+|[,;: ]+$","");
        return new VoiceDraft(title.isEmpty()?s:title,due);
    }
}
