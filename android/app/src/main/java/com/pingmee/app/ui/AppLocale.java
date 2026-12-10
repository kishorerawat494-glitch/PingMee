package com.pingmee.app.ui;

import android.app.LocaleManager;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.os.LocaleList;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Per-app language across UI, non-Activity alarms/widgets, and the Live UI language hint. */
public final class AppLocale {
    private static final String PREFS="pingmee-ui-language-v1", TAG="tag";
    private static final Set<String> SUPPORTED=new HashSet<>(Arrays.asList(
        "","en","hi","ru","fr","it","pt","es","de","ar","ja","ko","id"));
    private AppLocale(){}
    public static void set(Context context,String tag){
        if(!SUPPORTED.contains(tag))throw new IllegalArgumentException("Unsupported language");
        if(Build.VERSION.SDK_INT<33)context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putString(TAG,tag).commit();
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag));
        com.pingmee.app.feature.widget.WidgetLifecycle.refreshFromStore(context.getApplicationContext());
    }
    private static String selection(Context context){
        if(Build.VERSION.SDK_INT>=33){
            LocaleManager manager=context.getSystemService(LocaleManager.class);
            if(manager!=null)return manager.getApplicationLocales().toLanguageTags();
        }
        LocaleListCompat active=AppCompatDelegate.getApplicationLocales();
        if(!active.isEmpty())return active.toLanguageTags();
        return context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getString(TAG,"");
    }
    public static Context context(Context base){
        String tags=selection(base);
        if(tags.isEmpty())return base;
        LocaleList list=LocaleList.forLanguageTags(tags);
        if(list.isEmpty())return base;
        Configuration cfg=new Configuration(base.getResources().getConfiguration());
        cfg.setLocales(list);
        cfg.setLayoutDirection(list.get(0));
        return base.createConfigurationContext(cfg);
    }
    public static Locale locale(Context base){return context(base).getResources().getConfiguration().getLocales().get(0);}
    public static String geminiTag(){
        LocaleListCompat app=AppCompatDelegate.getApplicationLocales();
        Locale first=app.isEmpty()?Locale.getDefault():app.get(0);
        return (first==null?Locale.getDefault():first).toLanguageTag();
    }
}
