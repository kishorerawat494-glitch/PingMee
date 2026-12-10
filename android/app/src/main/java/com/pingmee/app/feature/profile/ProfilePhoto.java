package com.pingmee.app.feature.profile;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorSpace;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.util.Base64;
import com.pingmee.app.feature.auth.AuthGateway;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

public final class ProfilePhoto {
    private static final String BUCKET="pingmee-profile-photos";
    private static final int MAX_UPLOAD=262144;
    private ProfilePhoto(){}
    private static byte[] read(InputStream input,int limit) throws IOException{
        if(input==null)throw new IOException("empty");
        try(InputStream in=input;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] chunk=new byte[8192];int n;
            while((n=in.read(chunk))!=-1){if(out.size()+n>limit)throw new IOException("size");out.write(chunk,0,n);}
            return out.toByteArray();
        }
    }
    public static final class PreparationError extends IOException {
        private final String code;
        private PreparationError(String code, Exception cause) { super(code, cause); this.code = code; }
        public String code() { return code; }
    }
    public static byte[] jpeg(ContentResolver resolver, Uri uri, File cacheDir) throws PreparationError {
        return prepare(resolver, uri, cacheDir, false);
    }
    public static byte[] familyCoverWebP(ContentResolver resolver, Uri uri, File cacheDir) throws PreparationError {
        return prepare(resolver, uri, cacheDir, true);
    }
    private static byte[] prepare(ContentResolver resolver, Uri uri, File cacheDir, boolean cover) throws PreparationError {
        File source = null;
        Bitmap bitmap = null;
        try {
            if (uri == null || !"content".equals(uri.getScheme())) throw new IOException("Invalid photo URI");
            source = File.createTempFile("profile-photo-", ".tmp", cacheDir);
            try (InputStream in = resolver.openInputStream(uri); OutputStream out = new FileOutputStream(source)) {
                if (in == null) throw new IOException("Unreadable photo");
                ProfilePhotoSizing.copySource(in, out);
            }
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(source.getPath(), bounds);
            String mime = bounds.outMimeType;
            if (mime == null || !(cover ? mime.startsWith("image/") : mime.matches("image/(jpeg|png|webp)"))
                    || !ProfilePhotoSizing.allowedDimensions(bounds.outWidth, bounds.outHeight)) {
                throw new IOException("Unsupported photo");
            }
            bitmap = Build.VERSION.SDK_INT >= 28 ? decodeModern(source, cover ? 1024 : ProfilePhotoSizing.MAX_EDGE) : decodeLegacy(source, bounds, cover ? 1024 : ProfilePhotoSizing.MAX_EDGE);
            if (bitmap == null) throw new IOException("Unreadable photo");
            return cover ? coverWebP(bitmap) : compactJpeg(bitmap);
        } catch (ProfilePhotoSizing.SourceTooLarge error) {
            throw new PreparationError("photo_too_large", error);
        } catch (IOException | RuntimeException error) {
            throw new PreparationError("invalid_photo", error);
        } finally {
            if (bitmap != null) bitmap.recycle();
            if (source != null) source.delete();
        }
    }
    private static Bitmap decodeModern(File source, int limit) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(source), (decoder, info, unused) -> {
            int w = info.getSize().getWidth(), h = info.getSize().getHeight();
            int longest = Math.max(w, h);
            decoder.setTargetSize(ProfilePhotoSizing.fit(w, longest, limit), ProfilePhotoSizing.fit(h, longest, limit));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB));
        });
    }
    private static Bitmap decodeLegacy(File source, BitmapFactory.Options bounds, int target) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / (opts.inSampleSize * 2) >= target) opts.inSampleSize *= 2;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap decoded = BitmapFactory.decodeFile(source.getPath(), opts);
        if (decoded == null || !"image/jpeg".equals(bounds.outMimeType)) return decoded;
        int orientation;
        try {
            orientation = new ExifInterface(source.getPath()).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        } catch (IOException | RuntimeException ignored) { return decoded; }
        Matrix transform = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_ROTATE_90: transform.setRotate(90); break;
            case ExifInterface.ORIENTATION_ROTATE_180: transform.setRotate(180); break;
            case ExifInterface.ORIENTATION_ROTATE_270: transform.setRotate(270); break;
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: transform.setScale(-1, 1); break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL: transform.setScale(1, -1); break;
            case ExifInterface.ORIENTATION_TRANSPOSE: transform.setRotate(90); transform.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_TRANSVERSE: transform.setRotate(270); transform.postScale(-1, 1); break;
            default: return decoded;
        }
        Bitmap oriented = Bitmap.createBitmap(decoded, 0, 0, decoded.getWidth(), decoded.getHeight(), transform, true);
        if (oriented != decoded) decoded.recycle();
        return oriented;
    }
    private static byte[] coverWebP(Bitmap bitmap) throws IOException {
        int width = bitmap.getWidth(), height = bitmap.getHeight();
        int units = Math.min(width / 16, height / 9);
        if (units < 1) throw new IOException("Photo too small");
        int cropWidth = units * 16, cropHeight = units * 9;
        int left = (width - cropWidth) / 2, top = (height - cropHeight) / 2;
        Rect crop = new Rect(left, top, left + cropWidth, top + cropHeight);
        Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG);
        ByteArrayOutputStream encoded = new ByteArrayOutputStream(64 * 1024);
        Bitmap.CompressFormat format = Build.VERSION.SDK_INT >= 30
            ? Bitmap.CompressFormat.WEBP_LOSSY : Bitmap.CompressFormat.WEBP;
        int previous=0;
        for (int edge : new int[]{1024, 768, 512, 384}) {
            int outUnits = Math.min(units, edge / 16);
            if(outUnits==previous) continue;
            previous=outUnits;
            Bitmap normalized = Bitmap.createBitmap(outUnits * 16, outUnits * 9, Bitmap.Config.ARGB_8888);
            try {
                Canvas canvas = new Canvas(normalized);
                canvas.drawColor(Color.rgb(243, 245, 248));
                canvas.drawBitmap(bitmap, crop, new Rect(0, 0, normalized.getWidth(), normalized.getHeight()), filter);
                for (int quality : new int[]{88, 78, 68}) {
                    encoded.reset();
                    if (normalized.compress(format, quality, encoded) && encoded.size() <= MAX_UPLOAD)
                        return encoded.toByteArray();
                }
            } finally { normalized.recycle(); }
        }
        throw new IOException("Failed to compact family cover");
    }
    private static byte[] compactJpeg(Bitmap bitmap) throws IOException {
        int longest = Math.max(bitmap.getWidth(), bitmap.getHeight());
        ByteArrayOutputStream encoded = new ByteArrayOutputStream(32 * 1024);
        Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG);
        for (int edge : new int[]{ProfilePhotoSizing.MAX_EDGE, 384, 288, 216}) {
            int w = ProfilePhotoSizing.fit(bitmap.getWidth(), longest, edge);
            int h = ProfilePhotoSizing.fit(bitmap.getHeight(), longest, edge);
            Bitmap normalized = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            try {
                Canvas canvas = new Canvas(normalized);
                canvas.drawColor(Color.rgb(243, 245, 248));
                canvas.drawBitmap(bitmap, null, new Rect(0, 0, w, h), filter);
                for (int quality : new int[]{86, 76, 66}) {
                    encoded.reset();
                    if (!normalized.compress(Bitmap.CompressFormat.JPEG, quality, encoded)) break;
                    if (encoded.size() <= ProfilePhotoSizing.UPLOAD_TARGET) return encoded.toByteArray();
                }
            } finally { normalized.recycle(); }
        }
        throw new IOException("Failed to compact photo");
    }
    public static String run(AuthGateway auth,String owner,String binding,String action,byte[] image)throws Exception{
        if(!"https://jqaxymcmurmrfxzcezfv.supabase.co".equals(auth.projectEndpoint())||!owner.matches("[0-9a-f-]{36}")||!binding.equals(auth.sessionBinding())||!owner.equals(auth.familyOwner()))throw new IOException("account");
        AuthGateway.FamilySession session=auth.familyBackgroundSession(owner,binding);
        if(session==null||!owner.equals(session.owner())||session.token().isEmpty())throw new IOException("account");
        String path=owner+"/avatar.jpg";
        String url=auth.projectEndpoint()+"/storage/v1/object/"+BUCKET+("remove".equals(action)?"":"/"+path);
        HttpsURLConnection c=(HttpsURLConnection)new URL(url).openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setConnectTimeout(8000);c.setReadTimeout(12000);
            c.setRequestProperty("apikey",auth.publishableKey());c.setRequestProperty("Authorization","Bearer "+session.token());
            if(!"load".equals(action)){
                boolean remove="remove".equals(action);
                c.setRequestMethod(remove?"DELETE":"POST");c.setDoOutput(true);
                c.setRequestProperty("Content-Type",remove?"application/json":"image/jpeg");
                if(!remove){c.setRequestProperty("x-upsert","true");c.setRequestProperty("Cache-Control","max-age=0");}
                byte[] data=remove?new JSONObject().put("prefixes",new JSONArray().put(path)).toString().getBytes(StandardCharsets.UTF_8):image;
                if(data==null||data.length>MAX_UPLOAD)throw new IOException("size");
                c.setFixedLengthStreamingMode(data.length);
                if(!binding.equals(auth.sessionBinding())||!owner.equals(auth.familyOwner()))throw new IOException("account");
                try(OutputStream output=c.getOutputStream()){output.write(data);}
            }
            int code=c.getResponseCode();
            if("load".equals(action)&&code==404)return "";
            if(code<200||code>=300)throw new IOException("network");
            if("remove".equals(action))return "";
            byte[] data="upload".equals(action)?image:read(c.getInputStream(),MAX_UPLOAD);
            if(data==null||data.length<3||data[0]!=(byte)0xff||data[1]!=(byte)0xd8)throw new IOException("invalid");
            return "data:image/jpeg;base64,"+Base64.encodeToString(data,Base64.NO_WRAP);
        }finally{c.disconnect();}
    }
}
