package com.pingmee.app.feature.profile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

final class ProfilePhotoSizing {
    static final int MAX_EDGE = 512;
    static final int SOURCE_LIMIT = 20 * 1024 * 1024;
    static final int UPLOAD_TARGET = 128 * 1024;
    static final int MAX_DECODE_EDGE = 30000;
    static final long MAX_SOURCE_PIXELS = 120_000_000;

    private ProfilePhotoSizing() {}

    static boolean allowedDimensions(int width, int height) {
        return width > 0 && height > 0 && Math.max(width, height) <= MAX_DECODE_EDGE
            && (long) width * height <= MAX_SOURCE_PIXELS;
    }

    static int fit(int side, int longest, int limit) {
        return longest <= limit ? side : Math.max(1, (int) Math.round((double) side * limit / longest));
    }

    static int sampleSize(int longest) {
        int sample = 1;
        while (longest / (sample * 2) >= MAX_EDGE) sample *= 2;
        return sample;
    }

    static void copySource(InputStream input, OutputStream output) throws IOException {
        byte[] buffer = new byte[32 * 1024];
        int total = 0;
        for (int count; (count = input.read(buffer)) != -1; ) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Photo preparation interrupted");
            if (count > SOURCE_LIMIT - total) throw new SourceTooLarge();
            output.write(buffer, 0, count);
            total += count;
        }
        if (total == 0) throw new IOException("Empty photo");
    }

    static final class SourceTooLarge extends IOException {}
}
