package com.pingmee.app.feature.voice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Quarantines Gemini PCM until the complete turn is classified and every tool receipt was sent. */
final class ProviderTurnAudioGate {
    static final int MAX_BYTES=384_000;
    static final int MAX_PACKETS=128;
    record Call(String id,String name) {}
    record Turn(List<byte[]> pcm,boolean incomplete) {}
    private static final Set<String> TOOLS=Set.of("create_tasks","update_or_cancel_task","ask_clarification");
    private static final Set<String> DELIVERY=Set.of("exact_scheduled","inexact_fallback_permission_missing","inexact_fallback","schedule_pending");
    private static final Set<String> FAILURE=Set.of("needs_review","rejected","duplicate");
    private final Map<String,String> pending=new HashMap<>(), known=new HashMap<>();
    private final ArrayList<byte[]> audio=new ArrayList<>();
    private int bytes;
    private long generation;
    private boolean interrupted, invalid, lostAudio;

    synchronized long generation(){return generation;}

    synchronized boolean register(List<Call> calls){
        if(interrupted||invalid||calls.isEmpty()||calls.size()>3||known.size()+calls.size()>16)return false;
        for(Call call:calls){
            if(call.id()==null||call.id().isBlank()||call.id().length()>256||!TOOLS.contains(call.name())||
                known.putIfAbsent(call.id(),call.name())!=null){
                invalid=true;wipe();return false;
            }
            pending.put(call.id(),call.name());
        }
        // Earlier audio cannot be the answer to a call whose receipt has not been sent.
        wipe();
        return true;
    }

    synchronized boolean expects(long turn,String id,String name){
        return turn==generation&&!interrupted&&!invalid&&name.equals(pending.get(id));
    }

    /** Call only after the corresponding send returned successfully, under the same gate lock. */
    synchronized boolean sent(long turn,String id,String name,String status,String delivery){
        if(!expects(turn,id,name))return false;
        boolean valid=FAILURE.contains(status)||("ask_clarification".equals(name)?"awaiting_user".equals(status):
            "committed".equals(status)&&delivery!=null&&DELIVERY.contains(delivery));
        if(!valid){invalid=true;wipe();return false;}
        pending.remove(id);
        return true;
    }

    synchronized void stage(byte[] pcm){
        if(interrupted||invalid||lostAudio||!pending.isEmpty()){
            Arrays.fill(pcm,(byte)0);return;
        }
        if(pcm.length==0||(pcm.length&1)!=0||pcm.length>MAX_BYTES-bytes||audio.size()>=MAX_PACKETS){
            Arrays.fill(pcm,(byte)0);lostAudio=true;wipe();return;
        }
        audio.add(pcm);bytes+=pcm.length;
    }

    synchronized Turn complete(boolean hasUserEvidence){
        boolean incomplete=!pending.isEmpty();
        var verified=!interrupted&&!invalid&&!lostAudio&&!incomplete&&(hasUserEvidence||!known.isEmpty());
        List<byte[]> released=verified?List.copyOf(audio):List.of();
        if(verified){audio.clear();bytes=0;}else wipe();
        pending.clear();known.clear();interrupted=false;invalid=false;lostAudio=false;generation++;
        return new Turn(released,incomplete);
    }

    synchronized void interrupt(){
        generation++;interrupted=true;wipe();pending.clear();known.clear();
    }

    static void discard(List<byte[]> buffers){for(var p:buffers)Arrays.fill(p,(byte)0);}
    private void wipe(){discard(audio);audio.clear();bytes=0;}
}
