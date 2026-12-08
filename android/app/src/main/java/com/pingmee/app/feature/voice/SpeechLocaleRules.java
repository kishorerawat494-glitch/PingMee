package com.pingmee.app.feature.voice;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

public final class SpeechLocaleRules {
    private SpeechLocaleRules() {}
    public record Selection(String base, ArrayList<String> allowed) {
        public boolean canSwitch() {
            return allowed.stream().map(SpeechLocaleRules::language).distinct().limit(2).count()>1;
        }
    }
    public static String tag(String value) {
        if(value==null || !value.matches("[A-Za-z]{2,3}(?:[-_][A-Za-z0-9]{2,8}){0,3}"))return "";
        String out=Locale.forLanguageTag(value.replace('_','-')).toLanguageTag();
        return "und".equals(out)?"":out;
    }
    public static String language(String v) {
        return Locale.forLanguageTag(v).getLanguage();
    }
    public static Selection installed(List<String> reported,String fallback,String phone) {
        LinkedHashSet<String> found = new LinkedHashSet<>();
        if(reported!=null)for(String r:reported){
            String code=tag(r);
            if(!code.isEmpty() && found.size()<80)found.add(code);
        }
        String base=found.contains(fallback)?fallback:found.stream()
            .filter(x->language(x).equals(language(fallback))).findFirst().orElse("");
        if(base.isEmpty() && found.contains(phone))base=phone;
        if(base.isEmpty()&&!phone.isEmpty())base=found.stream()
            .filter(x->language(x).equals(language(phone))).findFirst().orElse("");
        if(base.isEmpty()&&found.size()==1)base=found.iterator().next();
        if(base.isEmpty())base=found.contains("en-IN")?"en-IN":found.contains("en-US")?"en-US":found.contains("hi-IN")?"hi-IN":fallback;
        // Never request unattended model downloads. If the selected base is absent,
        // use precise manual fallback rather than switching from a model we cannot verify.
        ArrayList<String> allowed=found.contains(base)?new ArrayList<>(found):new ArrayList<>();
        return new Selection(base,allowed);
    }
}
