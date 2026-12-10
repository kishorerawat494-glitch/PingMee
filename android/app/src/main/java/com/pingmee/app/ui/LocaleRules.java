package com.pingmee.app.ui;
import java.util.Locale;

/** Display matching only; does not rewrite the user's regional formatting choice. */
public final class LocaleRules {
    private LocaleRules(){}
    public static String primaryLanguage(String tags){
        if(tags==null||tags.trim().isEmpty())return "";
        String first=tags.split(",",2)[0].trim();
        String language=Locale.forLanguageTag(first).getLanguage();
        return "in".equals(language)?"id":language;
    }
}
