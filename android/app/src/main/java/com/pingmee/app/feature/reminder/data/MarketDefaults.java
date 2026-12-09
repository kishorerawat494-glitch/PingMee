package com.pingmee.app.feature.reminder.data;

import java.util.Locale;
import java.util.Set;
import java.util.Map;

public final class MarketDefaults {
    private static Set<String> set(String... values) {
        return java.util.Collections.unmodifiableSet(new java.util.HashSet<>(java.util.Arrays.asList(values)));
    }
    private static final Set<String> ISO=set(Locale.getISOCountries());
    public static final Set<String> SUPPORTED=set("en","hi","ru","es","pt","fr","de","ar","id","zh","ja");
    private static final Set<String> TRADITIONAL_REGIONS=set("TW","HK","MO");
    private static final Map<String,String> COUNTRY=regions();
    private static Map<String,String> regions(){
        Map<String,String> m=new java.util.HashMap<>();
        String[][] defs={{"ru","RU"},{"es","MX","ES","CO","AR","CL","PE"},{"pt","BR","PT"},{"fr","FR"},{"de","DE","AT"},
                         {"ar","EG","SA","JO","IQ"},{"id","ID"},{"ja","JP"},{"zh","CN"}};
        for (String[] def:defs)for(int i=1;i<def.length;i++)m.put(def[i],def[0]);
        return java.util.Collections.unmodifiableMap(m);
    }
    private MarketDefaults(){}
    public static String region(String network,String device){
        String n=validRegion(network);return n.isEmpty()?validRegion(device):n;
    }
    /** Keep formatting language independent of translated UI and use the detected region for auto currency. */
    public static String formattingLocale(String deviceTag,String region){
        Locale device=Locale.forLanguageTag(deviceTag==null?"":deviceTag.replace('_','-'));
        String country=validRegion(region);if(country.isEmpty())country=validRegion(device.getCountry());
        try {Locale.Builder builder=new Locale.Builder().setLocale(device);if(!country.isEmpty())builder.setRegion(country);return builder.build().toLanguageTag();}
        catch(java.util.IllformedLocaleException ignored){return country.isEmpty()?"en":"en-"+country;}
    }
    public static String validRegion(String value){
        String v=value==null?"":value.trim().toUpperCase(Locale.ROOT);return ISO.contains(v)?v:"";
    }
    public static String supportedPhone(String tag){
        if(tag==null||tag.trim().isEmpty())return "";
        Locale loc=Locale.forLanguageTag(tag.replace('_','-'));
        String lang=loc.getLanguage();
        if(lang.equals("zh")&&(loc.getScript().equals("Hant")||TRADITIONAL_REGIONS.contains(loc.getCountry())))return "";
        return SUPPORTED.contains(lang)?lang:"";
    }
    public static String autoLanguage(String phoneTag,String region){
        String lang=supportedPhone(phoneTag);
        if(!lang.isEmpty()&&!lang.equals("en"))return lang;
        if(simplifiedNotRequested(phoneTag))return "en";
        return COUNTRY.getOrDefault(region,"en");
    }
    private static boolean simplifiedNotRequested(String tag){
        if(tag==null)return false;
        Locale loc=Locale.forLanguageTag(tag.replace('_','-'));
        return loc.getLanguage().equals("zh")&&supportedPhone(tag).isEmpty();
    }
    public static boolean needsChoice(String phoneTag,String region){
        return supportedPhone(phoneTag).isEmpty()&&(simplifiedNotRequested(phoneTag)||!COUNTRY.containsKey(region));
    }
}
