package com.pingmee.app.feature.profile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public final class ProfilePhotoSizingCheck {
    static void expect(boolean value) {
        if (!value) throw new AssertionError("Sizing or stream limit assertion failed");
    }
    static InputStream stream(int size) {
        return new InputStream() {
            private int remaining = size;
            @Override public int read() { return remaining-- > 0 ? 0 : -1; }
            @Override public int read(byte[] out) {
                if (remaining <= 0) return -1;
                int count = Math.min(remaining, out.length);
                remaining -= count;
                return count;
            }
        };
    }
    public static void main(String[] args) throws IOException {
        expect(ProfilePhotoSizing.fit(4032, 4032, 512) == 512);
        expect(ProfilePhotoSizing.fit(3024, 4032, 512) == 384);
        expect(ProfilePhotoSizing.fit(1, 20000, 512) == 1);
        expect(ProfilePhotoSizing.fit(60, 80, 512) == 60);
        expect(ProfilePhotoSizing.allowedDimensions(12000, 8000));
        expect(!ProfilePhotoSizing.allowedDimensions(30000, 30000));
        expect(!ProfilePhotoSizing.allowedDimensions(30001, 2));
        expect(!ProfilePhotoSizing.allowedDimensions(0, 512));
        for (int edge = 1; edge <= 30000; edge++) {
            int sample = ProfilePhotoSizing.sampleSize(edge);
            expect((sample & (sample - 1)) == 0 && edge / sample < 1024);
            if (edge >= 512) expect(edge / sample >= 512);
        }
        int[] count = {0};
        OutputStream sink = new OutputStream() {
            @Override public void write(int b) { throw new AssertionError("Expected chunked copy"); }
            @Override public void write(byte[] bytes, int start, int length) { count[0] += length; }
        };
        ProfilePhotoSizing.copySource(stream(ProfilePhotoSizing.SOURCE_LIMIT), sink);
        expect(count[0] == ProfilePhotoSizing.SOURCE_LIMIT);
        count[0] = 0;
        try {
            ProfilePhotoSizing.copySource(stream(ProfilePhotoSizing.SOURCE_LIMIT + 1), sink);
            throw new AssertionError("Accepted oversized photo");
        } catch (ProfilePhotoSizing.SourceTooLarge expected) {
            expect(count[0] == ProfilePhotoSizing.SOURCE_LIMIT);
        }
        try {
            ProfilePhotoSizing.copySource(stream(0), sink);
            throw new AssertionError("Accepted empty photo");
        } catch (IOException expected) { expect(!(expected instanceof ProfilePhotoSizing.SourceTooLarge)); }
        System.out.println("PASS: aspect ratio, tiny-photo preservation, input bounds, safe decode sampling, stream size and empty photo");
    }
}
