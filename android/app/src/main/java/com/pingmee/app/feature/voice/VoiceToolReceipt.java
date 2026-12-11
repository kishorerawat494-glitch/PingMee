package com.pingmee.app.feature.voice;

import org.json.JSONException;
import org.json.JSONObject;

/** Only committed outcomes authorize a spoken success; review is never a write. */
final class VoiceToolReceipt {
    static final String COMMITTED="committed", NEEDS_REVIEW="needs_review";
    private VoiceToolReceipt() {}

    static JSONObject status(String status) throws JSONException {
        return new JSONObject().put("status",status);
    }
    static JSONObject needsReview(String operation) throws JSONException {
        return status(NEEDS_REVIEW).put("operation",operation).put("committed",false);
    }
    static JSONObject committed(String operation,int count) throws JSONException {
        if(count<1||count>6)throw new IllegalArgumentException("Invalid committed count");
        return status(COMMITTED).put("operation",operation).put("committed",true).put("count",count);
    }
    static String alarmDelivery(String alarm, boolean exactAllowed) {
        return switch(alarm) {
            case "exact", "alarm-clock" -> "exact_scheduled";
            case "inexact" -> exactAllowed ? "inexact_fallback" : "inexact_fallback_permission_missing";
            default -> "schedule_pending";
        };
    }
    static String batchDelivery(java.util.List<String> rows) {
        if(rows.isEmpty()||rows.contains("schedule_pending"))return "schedule_pending";
        if(rows.contains("inexact_fallback_permission_missing"))return "inexact_fallback_permission_missing";
        if(rows.contains("inexact_fallback"))return "inexact_fallback";
        return "exact_scheduled";
    }
    static JSONObject guestLimit(JSONObject result,int blocked)throws JSONException{
        return result.put("guest_limit",true).put("sign_in_required",true).put("blocked_count",blocked);
    }
}
