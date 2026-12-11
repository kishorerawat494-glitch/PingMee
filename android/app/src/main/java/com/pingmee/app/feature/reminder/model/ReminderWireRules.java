package com.pingmee.app.feature.reminder.model;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

/** Protocol values and explicit read-only compatibility for stored Build 105 records. */
public final class ReminderWireRules {
    public static final List<String> PRIORITIES=java.util.Collections.unmodifiableList(java.util.Arrays.asList("Low","Normal","High","Urgent"));
    private static final Set<String> ZONES=ZoneId.getAvailableZoneIds();
    private ReminderWireRules(){}

    public static ZoneId zoneOrNull(String raw){
        return raw!=null&&!raw.trim().isEmpty()&&ZONES.contains(raw)?ZoneId.of(raw):null;
    }
    public static ZoneId storedZone(String raw){
        ZoneId zone=zoneOrNull(raw);
        return zone==null?ZoneId.systemDefault():zone;
    }
    public static Instant instantOrNull(String raw){
        if(raw==null||raw.trim().isEmpty())return null;
        try{return Instant.parse(raw);}catch(DateTimeException invalid){return null;}
    }
    public static boolean isPriority(String raw){return raw!=null&&PRIORITIES.contains(raw);}
    public static String storedPriority(String raw){
        if("Important".equals(raw))return "High";
        return isPriority(raw)?raw:"Normal";
    }

    public record Announcement(String language,String text) {
        public static Announcement empty(){return new Announcement("","");}
        public Announcement {
            if(language==null||text==null)throw new IllegalArgumentException("Invalid announcement");
            if(!language.isEmpty()||!text.isEmpty()){
                if(!language.matches("[A-Za-z]{2,8}(?:-[A-Za-z0-9]{1,8}){0,7}")||language.length()>56||text.isBlank()
                    ||text.codePointCount(0,text.length())>240||text.codePoints().anyMatch(c->Character.isISOControl(c)
                        ||c>=0x202A&&c<=0x202E||c>=0x2066&&c<=0x2069||c==0x2028||c==0x2029))
                    throw new IllegalArgumentException("Invalid announcement");
                var locale=new java.util.Locale.Builder().setLanguageTag(language).build();
                if(locale.getLanguage().isEmpty())throw new IllegalArgumentException("Missing announcement language");
                language=locale.toLanguageTag(); text=text.strip();
                String script=switch(locale.getLanguage()){
                    case "hi","mr","ne" -> "DEVANAGARI";
                    case "ta" -> "TAMIL"; case "te" -> "TELUGU"; case "kn" -> "KANNADA";
                    case "ml" -> "MALAYALAM"; case "bn","as" -> "BENGALI"; case "gu" -> "GUJARATI";
                    case "pa" -> "PK".equals(locale.getCountry())?"ARABIC":"GURMUKHI";
                    case "ar","fa","ur" -> "ARABIC"; case "ru","uk","bg" -> "CYRILLIC";
                    case "ja" -> "JAPANESE"; case "ko" -> "KOREAN"; case "zh" -> "HAN";
                    case "en","fr","es","pt","de","it","id","tr","vi" -> "LATIN";
                    default -> "";
                };
                String explicit=locale.getScript();
                if(!explicit.isEmpty()){
                    String reported=switch(explicit){case "Jpan"->"JAPANESE";case "Kore"->"KOREAN";case "Hans","Hant"->"HAN";default->explicit;};
                    if("pa".equals(locale.getLanguage())&&("Arab".equals(explicit)||"Guru".equals(explicit)))script=reported;
                    else if(script.isEmpty())script=reported;
                    else if(!script.equals(reported)&&!("JAPANESE".equals(script)&&"Hani".equals(explicit))
                        &&!("KOREAN".equals(script)&&"Hang".equals(explicit))
                        &&("JAPANESE".equals(script)||"KOREAN".equals(script)||Character.UnicodeScript.forName(script)!=Character.UnicodeScript.forName(reported)))
                        throw new IllegalArgumentException("Announcement language and script disagree");
                }
                final String expected=script;
                if(text.codePoints().noneMatch(c->Character.isLetter(c)&&matchesScript(c,expected)))
                    throw new IllegalArgumentException("Announcement script does not match language");
            }
        }
        private static boolean matchesScript(int c,String expected){
            var script=Character.UnicodeScript.of(c);
            return switch(expected){
                case "" -> true;
                case "JAPANESE" -> script==Character.UnicodeScript.HAN||script==Character.UnicodeScript.HIRAGANA||script==Character.UnicodeScript.KATAKANA;
                case "KOREAN" -> script==Character.UnicodeScript.HANGUL||script==Character.UnicodeScript.HAN;
                default -> script==Character.UnicodeScript.forName(expected);
            };
        }
    }
}
