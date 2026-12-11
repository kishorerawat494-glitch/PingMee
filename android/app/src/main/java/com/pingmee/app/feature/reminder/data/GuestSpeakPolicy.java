package com.pingmee.app.feature.reminder.data;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Ordered, deterministic partial acceptance without consuming a slot for duplicates. */
final class GuestSpeakPolicy {
    private GuestSpeakPolicy(){}
    static String digest(String salt,String key){
        try{
            var hash=java.security.MessageDigest.getInstance("SHA-256");
            hash.update(salt.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            hash.update((byte)0);
            byte[] bytes=hash.digest(key.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var out=new StringBuilder(64);
            for(byte b:bytes){out.append(Character.forDigit((b>>>4)&15,16));out.append(Character.forDigit(b&15,16));}
            return out.toString();
        }catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    record Selection(List<Integer> accepted,int blocked) {}
    static Selection select(List<String> requested,Set<String> existing,int granted,int remaining){
        int limit=Math.min(granted,remaining),blocked=0;
        var seen=new HashSet<>(existing);
        List<Integer> accepted=new ArrayList<>();
        for(int i=0;i<requested.size();i++){
            if(!seen.add(requested.get(i)))continue;
            if(accepted.size()<limit)accepted.add(i);else blocked++;
        }
        return new Selection(List.copyOf(accepted),blocked);
    }
}
