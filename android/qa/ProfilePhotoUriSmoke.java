package com.pingmee.app.ui.screens;

import java.util.Arrays;

public final class ProfilePhotoUriSmoke {
    public static void main(String[] args) {
        int checks = 0;
        for (String mime : new String[] {"image/jpeg", "image/png", "image/webp", "IMAGE/WEBP"}) {
            var source = ProfilePhotoUri.decode("data:" + mime + ";base64,YWJj");
            if (source == null || !source.mime().equalsIgnoreCase(mime) ||
                    !Arrays.equals(source.bytes(), new byte[] {97, 98, 99})) {
                throw new AssertionError("URI failed for " + mime);
            }
            checks++;
        }
        for (String bad : new String[] {null, "", "file:///tmp/photo.jpg", "data:image/gif;base64,YWJj",
                "data:image/png,YWJj", "data:image/png;base64,", "data:image/png;base64,@@",
                "data:image/png;base64;param=abc,YWJj", "data:image/png;base64," + "A".repeat(6 * 1024 * 1024)}) {
            if (ProfilePhotoUri.decode(bad) != null) throw new AssertionError("Invalid photo URI accepted");
            checks++;
        }
        System.out.println("PASS " + checks + " bounded profile photo URI checks");
    }
}
