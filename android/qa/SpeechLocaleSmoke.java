package com.remindai.mvp;
import java.time.*;
import java.util.*;
public class SpeechLocaleSmoke {
 public static void main(String[] args) {
  var multi=SpeechLocaleRules.installed(List.of("en-US","hi_IN","ta-IN","bn-IN","ta-IN","invalid locale"),"hi-IN","en-IN");
  if(!multi.canSwitch()||!multi.base().equals("hi-IN")||multi.allowed().size()!=4)throw new AssertionError(multi);
  var single=SpeechLocaleRules.installed(List.of("ta-IN"),"hi-IN","en-IN");
  if(single.canSwitch()||!single.base().equals("ta-IN"))throw new AssertionError(single);
  var variants=SpeechLocaleRules.installed(List.of("en-US","en-IN"),"en-IN","en-US");
  if(variants.canSwitch())throw new AssertionError(variants);
  var missing=SpeechLocaleRules.installed(List.of(),"hi-IN","en-IN");
  if(missing.canSwitch()||!missing.base().equals("hi-IN"))throw new AssertionError(missing);
  long due=Instant.parse("2026-12-06T21:30:00Z").toEpochMilli();
  var formatted=ReminderAlertText.format(due,ZoneId.of("Asia/Kolkata"),Locale.forLanguageTag("en-IN"),false);
  if(!formatted.date().contains("7")||!formatted.time().startsWith("3:00")||!formatted.expanded("Date","Time").contains("\nTime:")||!formatted.collapsed("Date","Time").contains(" · Time:"))throw new AssertionError(formatted);
  var formatted24=ReminderAlertText.format(due,ZoneId.of("Asia/Kolkata"),Locale.forLanguageTag("en-IN"),true);
  if(!formatted24.time().equals("03:00"))throw new AssertionError(formatted24);
  System.out.println("Installed-only speech switching with manual fallback; notifications respect local date, zone and 12/24-hour time.");
 }
}
