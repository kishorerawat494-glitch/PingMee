package com.pingmee.app.feature.reminder.alarm;

/** AlarmManager registration is separate from committing the reminder. */
final class AlarmSchedulePolicy {
    enum Mode { CLOCK("alarm-clock"), EXACT("exact"), INEXACT("inexact");
        final String receipt;
        Mode(String receipt){this.receipt=receipt;}
    }
    interface Registration {
        void clock();
        void exact();
        void inexact();
    }
    private AlarmSchedulePolicy() {}
    static Mode register(boolean exactAllowed,boolean clockPreferred,Registration os) {
        if(exactAllowed) {
            if(clockPreferred)try{os.clock();return Mode.CLOCK;}catch(SecurityException revoked){}
            try{os.exact();return Mode.EXACT;}catch(SecurityException revoked){}
        }
        os.inexact();
        return Mode.INEXACT;
    }
    static boolean sameOccurrence(String owner,int revision,long due,String state,
                                  String currentOwner,int currentRevision,long currentDue,String currentState) {
        return owner.equals(currentOwner)&&revision==currentRevision&&due==currentDue&&state.equals(currentState);
    }
    static boolean confirmMatches(String owner,int revision,long occurrence,boolean exactAllowed,
                                  String receiptOwner,int receiptRevision,long receiptOccurrence,String mode) {
        return owner.equals(receiptOwner)&&revision==receiptRevision&&occurrence==receiptOccurrence
            &&(exactAllowed?("exact".equals(mode)||"alarm-clock".equals(mode)):"inexact".equals(mode));
    }
}
