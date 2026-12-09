package com.pingmee.app.feature.reminder.data;


import com.pingmee.app.feature.home.MainActivity;
import android.content.Context;
import org.json.JSONObject;

public final class NativeCopy {
    private NativeCopy(){}
    public static String language(Context context){
        try{
            String settings=context.getSharedPreferences("MainActivity",Context.MODE_PRIVATE).getString("ui_settings","{}");
            String choice=new JSONObject(settings).optString("uiLocale","auto");
            if(MarketDefaults.SUPPORTED.contains(choice))return choice;
        }catch(Exception ignored){}
        return context.getSharedPreferences("market_defaults",Context.MODE_PRIVATE).getString("language","en");
    }
    private static final java.util.concurrent.ConcurrentHashMap<String,JSONObject> packs=new java.util.concurrent.ConcurrentHashMap<>();
    private static JSONObject pack(Context context,String lang){
        return packs.computeIfAbsent(lang,key->{
            try(java.io.InputStream in=context.getAssets().open("i18n/"+key+".json");java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
                byte[] buffer=new byte[8192];int n;
                while((n=in.read(buffer))!=-1){if(out.size()+n>300000)return new JSONObject();out.write(buffer,0,n);}
                return new JSONObject(out.toString("UTF-8"));
            }catch(Exception e){return new JSONObject();}
        });
    }
    public static String text(Context c,String en){
        String lang=language(c);
        if(MarketDefaults.SUPPORTED.contains(lang)&&!lang.equals("en")&&!lang.equals("hi")&&!lang.equals("ru"))
            return pack(c,lang).optString(en,en);
        boolean hi="hi".equals(lang),ru="ru".equals(lang);
        if(!hi&&!ru)return en;
        return switch(en){
            case "Reminder" -> hi?"रिमाइंडर":"Напоминание";
            case "Event" -> hi?"इवेंट":"Событие";
            case "Date" -> hi?"तारीख":"Дата";
            case "Time" -> hi?"समय":"Время";
            case "Reminder alerts" -> hi?"रिमाइंडर अलर्ट":"Уведомления о напоминаниях";
            case "PingMee reminder" -> hi?"PingMee रिमाइंडर":"Напоминание PingMee";
            case "Your reminder is due" -> hi?"रिमाइंडर का समय हो गया":"Время напоминания";
            case "Snooze 10 min" -> hi?"10 मिनट बाद":"Отложить на 10 мин";
            case "Family reminder due" -> hi?"परिवार के रिमाइंडर का समय हो गया":"Время семейного напоминания";
            case "Unlock and open PingMee for reminder details." -> hi?"रिमाइंडर देखने के लिए फ़ोन अनलॉक करें और PingMee खोलें।":"Разблокируйте экран и откройте PingMee, чтобы посмотреть детали.";
            case "Could not save action. Try again." -> hi?"बदलाव सेव नहीं हुआ। फिर कोशिश करें।":"Не удалось сохранить действие. Попробуйте ещё раз.";
            case "Done" -> hi?"पूरा":"Готово";
            case "No device voice is ready." -> hi?"आवाज़ उपलब्ध नहीं है।":"Голос недоступен.";
            case "Install an offline text-to-speech voice in Android Settings." -> hi?"Android सेटिंग्स में ऑफ़लाइन आवाज़ इंस्टॉल करें।":"Установите офлайн-голос в настройках Android.";
            case "Reminders exported" -> hi?"रिमाइंडर एक्सपोर्ट हुए":"Напоминания экспортированы";
            case "Could not save the export" -> hi?"एक्सपोर्ट सेव नहीं हुआ":"Не удалось сохранить файл";
            case "Export unavailable" -> hi?"एक्सपोर्ट उपलब्ध नहीं है":"Экспорт недоступен";
            case "Cancel" -> hi?"रद्द करें":"Отмена";
            case "Back" -> hi?"वापस":"Назад";
            case "Review" -> hi?"देखें":"Проверить";
            case "Save all" -> hi?"सभी सेव करें":"Сохранить все";
            case "Plan a week" -> hi?"हफ़्ते की योजना":"План на неделю";
            case "Enter one task per line, for the next 7 calendar days. Review before saving." -> hi?"अगले 7 दिनों के लिए हर लाइन पर एक काम लिखें। सेव करने से पहले जाँचें।":"Введите по одному напоминанию на строку на ближайшие 7 дней. Проверьте перед сохранением.";
            default -> en;
        };
    }
}
