package com.pingmee.app.feature.voice;
import java.util.Locale;
/** Android Voice has no gender field. Match only explicit whole-word labels. */
public final class VoicePreferenceRules {
 private VoicePreferenceRules() {}
 public static String style(String raw){return "Male".equals(raw)||"Female".equals(raw)?raw:"Auto";}
 public static float rate(double value){return (float)(Double.isFinite(value)?Math.max(0.75,Math.min(1.25,value)):0.95);}
 public static String cloudVoice(String style){return "Male".equals(style)?"Charon":"Aoede";}
 public static boolean matchesStyle(String name,String style){
  if(!"Male".equals(style)&&!"Female".equals(style))return true;
  if(name==null)return false;
  return name.toLowerCase(Locale.ROOT).matches(".*(?:^|[^a-z])"+style.toLowerCase(Locale.ROOT)+"(?:$|[^a-z]).*");
 }
}
