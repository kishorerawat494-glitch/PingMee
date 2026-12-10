package com.pingmee.app.ui.screens;

import java.util.Base64;
import java.util.Locale;
import java.util.Set;

/** The app only accepts a bounded base64 data URI, never external URLs or implicit MIME defaults. */
final class ProfilePhotoUri {
    private static final int MAX_ENCODED_SIZE = 6 * 1024 * 1024;
    private static final Set<String> ALLOWED_MIMES = Set.of("image/jpeg", "image/png", "image/webp");

    record Source(String mime, byte[] bytes) {}

    private ProfilePhotoUri() {}

    static Source decode(String raw) {
        if (raw == null || raw.length() > MAX_ENCODED_SIZE || !raw.regionMatches(true, 0, "data:", 0, 5))
            return null;
        int delimiter = raw.indexOf(',');
        if (delimiter <= 5 || delimiter > 64 || delimiter == raw.length() - 1) return null;
        String header = raw.substring(5, delimiter).toLowerCase(Locale.ROOT);
        if (!header.endsWith(";base64")) return null;
        String mime = header.substring(0, header.length() - 7);
        if (!ALLOWED_MIMES.contains(mime)) return null;
        try {
            byte[] bytes = Base64.getDecoder().decode(raw.substring(delimiter + 1));
            return bytes.length == 0 ? null : new Source(mime, bytes);
        } catch (IllegalArgumentException invalidBase64) {
            return null;
        }
    }
}
