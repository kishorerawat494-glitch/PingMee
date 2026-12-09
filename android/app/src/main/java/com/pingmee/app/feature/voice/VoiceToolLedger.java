package com.pingmee.app.feature.voice;
import java.util.HashSet;
/** Session-local, fail-closed deduplication; never evict old IDs during a session. */
public final class VoiceToolLedger {
 private final int max; private final HashSet<String> seen=new HashSet<>();
 public VoiceToolLedger(int max){if(max<1)throw new IllegalArgumentException();this.max=max;}
 public enum Decision { NEW, DUPLICATE, REJECTED }
 public synchronized Decision record(String id){
  if(id==null||id.isBlank()||id.length()>256)return Decision.REJECTED;
  if(seen.contains(id))return Decision.DUPLICATE;
  if(seen.size()>=max)return Decision.REJECTED;
  seen.add(id);return Decision.NEW;
 }
 public boolean accept(String id){return record(id)==Decision.NEW;}
}
