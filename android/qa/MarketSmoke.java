package com.remindai.mvp;

import java.time.*;

public class MarketSmoke {
    private static void eq(Object a,Object b){if(!a.equals(b))throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        eq(MarketDefaults.region("ru","US"),"RU");
        eq(MarketDefaults.region("","IN"),"IN");
        eq(MarketDefaults.region(null,"ZZ"),"");
        eq(MarketDefaults.autoLanguage("en","RU"),"ru");
        eq(MarketDefaults.autoLanguage("ru","US"),"ru");
        eq(MarketDefaults.autoLanguage("hi","GB"),"hi");
        eq(MarketDefaults.autoLanguage("en","IN"),"en");
        eq(MarketDefaults.autoLanguage("fr","FR"),"fr");
        ZonedDateTime now=LocalDateTime.parse("2026-12-06T11:00").atZone(ZoneId.of("Europe/Moscow"));
        var explicit=SmartPlanner.analyse("Завтра в восемь вечера напомни позвонить маме",now);
        eq(explicit.kind,"reminder");eq(explicit.time,LocalTime.of(20,0));eq(explicit.title,"позвонить маме");eq(explicit.day,now.toLocalDate().plusDays(1));
        var ambiguous=SmartPlanner.analyse("Завтра в 8 напомни позвонить маме",now);
        eq(ambiguous.kind,"clarify");eq(ambiguous.choices.get(0),LocalTime.of(8,0));eq(ambiguous.choices.get(1),LocalTime.of(20,0));
        var stop=SmartPlanner.analyse("Не напоминай завтра в восемь вечера",now);
        eq(stop.kind,"message");
        System.out.println("Market detection and basic Russian reminder rules passed.");
    }
}
