package com.pingmee.app.feature.profile;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

public class FamilyPhotoEncodingTest {
    @Test public void fullWebpFrameAcrossPortraitSquareAndLandscape() throws Exception {
        for (int[] dimensions : new int[][]{{900, 1600}, {1400, 1400}, {1600, 900}}) {
            int width = dimensions[0], height = dimensions[1];
            Bitmap input = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(input);
            Paint paint = new Paint();
            canvas.drawColor(Color.WHITE);
            paint.setColor(Color.RED);
            canvas.drawRect(0, 0, width, height / 8f, paint);
            paint.setColor(Color.BLUE);
            canvas.drawRect(0, height * 7 / 8f, width, height, paint);
            paint.setColor(Color.GREEN);
            canvas.drawRect(0, 0, width / 8f, height, paint);
            paint.setColor(Color.YELLOW);
            canvas.drawRect(width * 7 / 8f, 0, width, height, paint);
            byte[] bytes;
            try { bytes = ProfilePhoto.coverWebP(input); }
            finally { input.recycle(); }
            assertTrue(bytes.length > 12 && bytes.length <= 262144);
            assertEquals("WEBP", new String(bytes, 8, 4, StandardCharsets.US_ASCII));
            Bitmap decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            assertNotNull(decoded);
            try {
                int w = decoded.getWidth(), h = decoded.getHeight();
                assertTrue(Math.max(w, h) <= 1024);
                assertEquals((double) width / height, (double) w / h, 0.01);
                assertColor(Color.RED, decoded.getPixel(w / 2, h / 16));
                assertColor(Color.BLUE, decoded.getPixel(w / 2, h * 15 / 16));
                assertColor(Color.GREEN, decoded.getPixel(w / 16, h / 2));
                assertColor(Color.YELLOW, decoded.getPixel(w * 15 / 16, h / 2));
            } finally { decoded.recycle(); }
        }
    }

    private static void assertColor(int expected, int actual) {
        assertEquals(Color.red(expected), Color.red(actual), 28);
        assertEquals(Color.green(expected), Color.green(actual), 28);
        assertEquals(Color.blue(expected), Color.blue(actual), 28);
    }
}
