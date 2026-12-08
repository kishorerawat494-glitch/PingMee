package com.pingmee.app.feature.reminder.alarm;

import java.util.Locale;
import java.util.regex.Pattern;

public final class AlarmCopyRules {
    private AlarmCopyRules(){}
    private static final Pattern ACQUIRE=Pattern.compile("(?iu)\\b(?:buy|purchase|order|refill|pick up|kharid\\w*|khareed\\w*|kupit\\w*)\\b|खरीद|मँगवा|मंगवा|заказать|купить|аптек");
    private static final Pattern TAKE=Pattern.compile("(?iu)\\b(?:medicine|medication|meds|tablet|pill|dose|dawai|davai|dava|dawa|goli|davaai|dawaai)\\b|दवाइ|दवाई|दवा|गोली|лекарств|таблетк");
    public static boolean medicine(String title){
        return title!=null && !ACQUIRE.matcher(title).find() && TAKE.matcher(title.toLowerCase(Locale.ROOT)).find();
    }
}
