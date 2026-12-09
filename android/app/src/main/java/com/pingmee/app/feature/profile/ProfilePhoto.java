package com.pingmee.app.feature.profile;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.util.Base64;
import com.pingmee.app.feature.auth.AuthGateway;
import java.io.*;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

public final class ProfilePhoto {
    private static final String BUCKET="pingmee-profile-photos";
    private static final int MAX_UPLOAD=262144, MAX_SOURCE=5*1024*1024;
    private ProfilePhoto(){}
    private static byte[] read(InputStream input,int limit) throws IOException{
        if(input==null)throw new IOException("empty");
        try(InputStream in=input;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] chunk=new byte[8192];int n;
            while((n=in.read(chunk))!=-1){if(out.size()+n>limit)throw new IOException("size");out.write(chunk,0,n);}
            return out.toByteArray();
        }
    }
    public static byte[] jpeg(ContentResolver resolver,Uri uri)throws Exception{
        if(uri==null||!"content".equals(uri.getScheme()))throw new IOException("invalid");
        String mime=resolver.getType(uri);
        if(mime!=null&&!mime.matches("image/(jpeg|png|webp)"))throw new IOException("invalid");
        byte[] source=read(resolver.openInputStream(uri),MAX_SOURCE);
        Bitmap bitmap;
        if(Build.VERSION.SDK_INT>=28){
            bitmap=ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(source)),(decoder,info,src)->{
                int w=info.getSize().getWidth(),h=info.getSize().getHeight();
                if(w<=0||h<=0||w>30000||h>30000)throw new IllegalArgumentException("image");
                int edge=Math.max(w,h);
                if(edge>512)decoder.setTargetSize(Math.max(1,w*512/edge),Math.max(1,h*512/edge));
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
        }else{
            BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;
            BitmapFactory.decodeByteArray(source,0,source.length,bounds);
            int edge=Math.max(bounds.outWidth,bounds.outHeight);
            if(bounds.outWidth<=0||bounds.outHeight<=0||edge>30000)throw new IOException("invalid");
            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=1;while(edge/opts.inSampleSize>512)opts.inSampleSize*=2;
            bitmap=BitmapFactory.decodeByteArray(source,0,source.length,opts);
        }
        if(bitmap==null)throw new IOException("invalid");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try{if(!bitmap.compress(Bitmap.CompressFormat.JPEG,86,out)||out.size()>MAX_UPLOAD)throw new IOException("size");return out.toByteArray();}
        finally{bitmap.recycle();}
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
