package com.pingmee.app.feature.family.data;


import com.pingmee.app.feature.auth.AuthGateway;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;
import org.json.JSONTokener;

public final class FamilyGateway {
    public static final String PROJECT = "https://jqaxymcmurmrfxzcezfv.supabase.co";
    private final AuthGateway auth;
    public FamilyGateway(AuthGateway auth){this.auth=auth;}
    public boolean configured(){return PROJECT.equals(auth.projectEndpoint());}
    public void publishName(String name) throws Exception {
        if(!configured()||name==null)return;
        name=name.trim();
        if(name.isEmpty()||name.codePointCount(0,name.length())>60)return;
        String token=auth.assistantAccessToken();
        if(token.isEmpty())return;
        HttpsURLConnection c=(HttpsURLConnection)new URL(PROJECT+"/rest/v1/pingmee_profiles?on_conflict=user_id").openConnection();
        try {
            c.setRequestMethod("POST");c.setConnectTimeout(4500);c.setReadTimeout(5000);
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);
            c.setRequestProperty("apikey",auth.publishableKey());
            c.setRequestProperty("Authorization","Bearer "+token);
            c.setRequestProperty("Content-Type","application/json");
            c.setRequestProperty("Prefer","resolution=merge-duplicates,return=minimal");
            byte[] bytes=new JSONObject().put("display_name",name).toString().getBytes(StandardCharsets.UTF_8);
            c.setDoOutput(true);c.setFixedLengthStreamingMode(bytes.length);
            try(OutputStream out=c.getOutputStream()){out.write(bytes);}
            c.getResponseCode();
        }finally{c.disconnect();}
    }
    public Object call(String action, JSONObject args) throws Exception {
        if(!configured())throw new IOException("unavailable");
        String token=auth.assistantAccessToken();
        if(token.isEmpty())throw new IOException("unauthorized");
        JSONObject body=new JSONObject().put("action",action).put("args",args);
        HttpsURLConnection c=(HttpsURLConnection)new URL(PROJECT+"/rest/v1/rpc/pingmee_family").openConnection();
        try {
            c.setRequestMethod("POST");c.setConnectTimeout(8000);c.setReadTimeout(12000);
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);
            c.setRequestProperty("apikey",auth.publishableKey());
            c.setRequestProperty("Authorization","Bearer "+token);
            c.setRequestProperty("Content-Type","application/json");
            c.setRequestProperty("Accept","application/json");
            byte[] bytes=body.toString().getBytes(StandardCharsets.UTF_8);
            c.setDoOutput(true);c.setFixedLengthStreamingMode(bytes.length);
            try(OutputStream out=c.getOutputStream()){out.write(bytes);}
            int code=c.getResponseCode();
            if(code==401)throw new IOException("unauthorized");
            if(code==403)throw new IOException("denied");
            if(code==400||code==409)throw new IOException("invalid");
            if(code!=200)throw new IOException("unavailable");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream buf=new ByteArrayOutputStream()){
                byte[] chunk=new byte[4096];int n;
                while((n=in.read(chunk))!=-1){if(buf.size()+n>1_000_000)throw new IOException("unavailable");buf.write(chunk,0,n);}
                return new JSONTokener(buf.toString("UTF-8")).nextValue();
            }
        } finally {c.disconnect();}
    }
}
