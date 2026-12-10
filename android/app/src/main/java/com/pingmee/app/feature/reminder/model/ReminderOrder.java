package com.pingmee.app.feature.reminder.model;

import java.util.Locale;
import java.util.Set;

/** Shared overlap rules: only the same title, category and time is a duplicate. */
public final class ReminderOrder {
    private static final Set<String> CATEGORIES=Set.of("Personal","Work","Health","Study","Bills","Other");
    private ReminderOrder() {}
    public static String category(String value) {
        return value!=null&&CATEGORIES.contains(value)?value:"Personal";
    }
    public static String key(long when,String title,String category) {
        return when+"|"+category(category)+"|"+title.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+"," ");
    }
    public static int rank(String category,String priority) {
        int categoryRank="Health".equals(category)?0:10;
        int rank=switch(priority==null?"":priority.toLowerCase(Locale.ROOT)){
            case "urgent" -> 0;
            case "important","high" -> 1;
            case "low" -> 3;
            default -> 2;
        };
        return categoryRank+rank;
    }
}
