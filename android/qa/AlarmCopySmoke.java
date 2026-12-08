package com.remindai.mvp;
public class AlarmCopySmoke {
  public static void main(String[] args){
    for(String title:new String[]{"Take medicine","Evening pill","Dawai lena","दवाई लेने का समय","Принять лекарство"})
      if(!AlarmCopyRules.medicine(title))throw new AssertionError(title);
    for(String title:new String[]{"Buy medicine","Refill medication","दवाई खरीदना","Заказать лекарство","Call Rahul"})
      if(AlarmCopyRules.medicine(title))throw new AssertionError(title);
    System.out.println("Medicine reminders classify in English, Hindi/Hinglish, Russian without treating purchases as doses.");
  }
}
