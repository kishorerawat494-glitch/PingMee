package com.pingmee.app.feature.auth;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class PasswordSignInOutcomeTest {
    @Test public void typedBadCredentialsOnly() {
        assertEquals(AccountEvent.INVALID_CREDENTIALS,AccountEvent.passwordRejection(400,"invalid_credentials"));
        assertEquals(AccountEvent.INVALID_CREDENTIALS,AccountEvent.passwordRejection(401,"invalid_credentials"));
        assertEquals(AccountEvent.UNAVAILABLE,AccountEvent.passwordRejection(400,""));
        assertEquals(AccountEvent.UNAVAILABLE,AccountEvent.passwordRejection(403,"provider_disabled"));
    }

    @Test public void distinguishesConfirmationRateLimitAndServiceFailure() {
        assertEquals(AccountEvent.EMAIL_NOT_CONFIRMED,AccountEvent.passwordRejection(400,"email_not_confirmed"));
        assertEquals(AccountEvent.RATE_LIMITED,AccountEvent.passwordRejection(429,"invalid_credentials"));
        assertEquals(AccountEvent.NETWORK,AccountEvent.passwordRejection(408,"invalid_credentials"));
        assertEquals(AccountEvent.NETWORK,AccountEvent.passwordRejection(502,"invalid_credentials"));
    }

    @Test public void existingSignupAndCodePoliciesRemain() {
        assertEquals(AccountEvent.SIGN_UP_FAILED,AccountEvent.rejected("signup",400));
        assertEquals(AccountEvent.INVALID_CODE,AccountEvent.rejected("verify_signup",400));
    }
}
