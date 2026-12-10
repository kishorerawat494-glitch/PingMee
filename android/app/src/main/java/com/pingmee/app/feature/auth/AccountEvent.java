package com.pingmee.app.feature.auth;

/** Domain outcomes, never inferred from messages shown to the user. */
public enum AccountEvent {
    SUCCESS, SIGNED_OUT, SIGNED_OUT_LOCAL_ONLY, CHECK_EMAIL_CODE, CHECK_EMAIL_RESET,
    INVALID_CREDENTIALS, INVALID_CODE, EXTERNAL_SIGN_IN, SIGN_UP_FAILED, RESEND_SENT,
    DELETION_IN_REVIEW, DELETION_PENDING, DELETION_NONE, DELETION_UNKNOWN, RATE_LIMITED,
    NETWORK, UNAVAILABLE, ACCOUNT_CHANGED, INVALID_LINK, PASSWORD_RESET,
    PASSWORD_RESET_LOCAL_ONLY, GOOGLE_UNAVAILABLE, DELETION_CANCELLED, INVALID_INPUT;

    public boolean sessionChanged() {
        return this == SUCCESS || this == SIGNED_OUT || this == SIGNED_OUT_LOCAL_ONLY;
    }

    public boolean awaitingCode(boolean previous) {
        return this == CHECK_EMAIL_CODE || (previous && !sessionChanged());
    }

    public static AccountEvent rejected(String action,int status) {
        if(status==429)return RATE_LIMITED;
        if("delete_account".equals(action)||"deletion_status".equals(action))return DELETION_UNKNOWN;
        if(status>=500||status==408)return NETWORK;
        return switch(action){
            case "verify_signup" -> INVALID_CODE;
            case "signup" -> SIGN_UP_FAILED;
            case "signin" -> INVALID_CREDENTIALS;
            default -> UNAVAILABLE;
        };
    }
}
