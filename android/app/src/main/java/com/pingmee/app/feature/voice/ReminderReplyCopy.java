package com.pingmee.app.feature.voice;

import android.content.Context;
import android.content.res.Configuration;
import com.pingmee.app.R;
import com.pingmee.app.ui.AppLocale;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class ReminderReplyCopy {
    private static final Set<String> SUPPORTED=Set.of("en","hi","ru","fr","it","pt","es","de","ar","ja","ko","id");
    record Reply(String text,Locale locale) {}
    private ReminderReplyCopy() {}
    private static Context localized(Context app,String language) {
        Locale locale=Locale.forLanguageTag(language==null?"":language);
        if(!SUPPORTED.contains(locale.getLanguage()))return AppLocale.context(app);
        Configuration configuration=new Configuration(app.getResources().getConfiguration());
        configuration.setLocale(locale);
        return app.createConfigurationContext(configuration);
    }
    private static Locale locale(Context c){return c.getResources().getConfiguration().getLocales().get(0);}
    static Reply phrase(Context app,String language,int id){
        Context c=localized(app,language);return new Reply(c.getString(id),locale(c));
    }
    static int alarmWarning(String status) {
        if(status==null||"exact".equals(status)||"alarm-clock".equals(status))return 0;
        return "inexact".equals(status)?R.string.pm_saved_android_may_deliver_the_alert_later:
            R.string.pm_saved_check_alert_permissions;
    }
    static Reply committed(Context app,List<StructuredVoiceActions.Saved> rows,String language) {
        Context c=localized(app,language); Locale l=locale(c);
        boolean blocked=rows.stream().anyMatch(s->!"exact".equals(s.alarmStatus())&&!"alarm-clock".equals(s.alarmStatus())&&!"inexact".equals(s.alarmStatus()));
        if(blocked)return new Reply(c.getString(R.string.pm_saved_check_alert_permissions),l);
        if(rows.stream().anyMatch(s->"inexact".equals(s.alarmStatus())))
            return new Reply(c.getString(R.string.pm_saved_android_may_deliver_the_alert_later),l);
        if(rows.size()!=1)return new Reply(c.getString(R.string.pm_reminder_saved),l);
        var row=rows.get(0);
        String due=DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM,FormatStyle.SHORT).withLocale(l)
            .format(java.time.LocalDateTime.of(row.day(),row.clock()));
        return new Reply(c.getString(R.string.pm_voice_committed_for,due),l);
    }
    static Reply clarification(Context app,StructuredVoicePlan.Clarification proposal){
        List<String> fields=proposal.fields();
        int id=fields.contains("target")?R.string.pm_voice_which_reminder:
            fields.contains("title")?R.string.pm_voice_what_remind:
            fields.contains("date")||fields.contains("time")||fields.contains("timezone")?R.string.pm_voice_when_remind:
            R.string.pm_voice_reminders_only;
        return phrase(app,proposal.language(),id);
    }
    static Reply withGuestLimit(Context app,Reply copy){
        var extra=phrase(app,copy.locale().toLanguageTag(),R.string.pm_guest_speak_blocked);
        return new Reply(copy.text()+" "+extra.text(),copy.locale());
    }
}
