package com.pingmee.app.feature.reminder.alarm;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;

public final class ReminderAlertText {
    private ReminderAlertText() {}
    public record Schedule(String date, String time) {
        String collapsed(String dateLabel,String timeLabel) { return dateLabel+": "+date+" · "+timeLabel+": "+time; }
        String expanded(String dateLabel,String timeLabel) { return dateLabel+": "+date+"\n"+timeLabel+": "+time; }
    }
    static Schedule format(long at,ZoneId zone,Locale locale,boolean clock24) {
        var t=Instant.ofEpochMilli(at).atZone(zone);
        return new Schedule(
          DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(t),
          DateTimeFormatter.ofPattern(clock24?"HH:mm":"h:mm a",locale).format(t));
    }
}
