package com.remindai.mvp;

import java.time.DayOfWeek;
import java.time.temporal.WeekFields;
import java.util.Locale;
public class GlobalMarketSmoke {
    private static void expect(Object a,Object b){if(!a.equals(b))throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        expect(MarketDefaults.SUPPORTED.size(),11);
        String[][] scenarios={{"es-MX","US","es"},{"en-IE","BR","pt"},{"en-GB","FR","fr"},{"en-US","DE","de"},{"ar-SA","FR","ar"},{"en-US","EG","ar"},
                               {"in-ID","ID","id"},{"en-US","ID","id"},{"zh-Hans","US","zh"},{"zh-Hant-TW","CN","en"},{"zh-HK","CN","en"},
                               {"ja-JP","JP","ja"},{"hi-IN","JP","hi"},{"en-IN","IN","en"},{"uk-UA","UA","en"},{"ru-RU","US","ru"}};
        for(String[] s:scenarios)expect(MarketDefaults.autoLanguage(s[0],s[1]),s[2]);
        expect(MarketDefaults.needsChoice("uk-UA","UA"),true);
        expect(MarketDefaults.needsChoice("zh-HK","CN"),true);
        expect(MarketDefaults.needsChoice("en-US","JP"),false);
        expect(MarketDefaults.region("","BR"),"BR");expect(MarketDefaults.region("ru","US"),"RU");
        expect(WeekFields.of(Locale.US).getFirstDayOfWeek(),DayOfWeek.SUNDAY);
        expect(WeekFields.of(Locale.GERMANY).getFirstDayOfWeek(),DayOfWeek.MONDAY);
        System.out.println("Global market fallback and week-start rules passed.");
    }
}
