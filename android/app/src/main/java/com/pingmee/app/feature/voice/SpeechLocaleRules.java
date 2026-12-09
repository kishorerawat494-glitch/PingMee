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
        return Locale.forLanguageTag(tag(v)).getLanguage();
    }
    /** A provider-reported detection must belong to an installed allowed language. */
    public static boolean acceptsDetection(Selection selected,String reported){
        String detected=tag(reported);
        if(selected==null||detected.isEmpty())return false;
        String lang=language(detected);
        return selected.allowed().stream().anyMatch(x->language(x).equals(lang));
    }
    public static Selection installed(List<String> reported,String fallback,String phone) {
        fallback=tag(fallback); phone=tag(phone);
        final String requested=fallback.isEmpty()?"en-IN":fallback;
        final String device=phone;
        LinkedHashSet<String> found = new LinkedHashSet<>();
        if(reported!=null)for(String r:reported){
            String code=tag(r);
            if(!code.isEmpty() && found.size()<80)found.add(code);
        }
        String base=found.contains(requested)?requested:found.stream()
            .filter(x->language(x).equals(language(requested))).findFirst().orElse("");
        if(base.isEmpty() && found.contains(phone))base=phone;
        if(base.isEmpty()&&!phone.isEmpty())base=found.stream()
            .filter(x->language(x).equals(language(device))).findFirst().orElse("");
        if(base.isEmpty()&&found.size()==1)base=found.iterator().next();
        if(base.isEmpty())base=found.contains("en-IN")?"en-IN":found.contains("en-US")?"en-US":found.contains("hi-IN")?"hi-IN":requested;
        // Never request unattended model downloads. If the selected base is absent,
        // use precise manual fallback rather than switching from a model we cannot verify.
        ArrayList<String> allowed=found.contains(base)?new ArrayList<>(found):new ArrayList<>();
        return new Selection(base,allowed);
    }
}
