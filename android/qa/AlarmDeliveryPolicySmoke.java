package com.pingmee.app.feature.reminder.alarm;

public final class AlarmDeliveryPolicySmoke {
    private static void expect(String actual, String expected) {
        if (!actual.equals(expected)) throw new AssertionError(actual + " != " + expected);
    }

    public static void main(String[] args) {
        expect(AlarmDeliveryPolicy.presentation(false, false, false), AlarmDeliveryPolicy.STANDARD);
        expect(AlarmDeliveryPolicy.presentation(true, false, true), AlarmDeliveryPolicy.PERMISSION_REQUIRED);
        expect(AlarmDeliveryPolicy.presentation(true, true, false), AlarmDeliveryPolicy.CHANNEL_TOO_QUIET);
        expect(AlarmDeliveryPolicy.presentation(true, true, true), AlarmDeliveryPolicy.FULL_SCREEN);
        expect(AlarmDeliveryPolicy.target(14L, 1, true), "14/1");
        expect(AlarmDeliveryPolicy.target(14L, 2, true), "14/2");
        expect(AlarmDeliveryPolicy.target(14L, 1, false), AlarmDeliveryPolicy.target(14L, 2, false));
        System.out.println("PASS: lock-screen eligibility, permissions fallback, and occurrence-specific action identity.");
    }
}
