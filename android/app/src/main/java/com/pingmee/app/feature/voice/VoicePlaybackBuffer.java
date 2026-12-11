package com.pingmee.app.feature.voice;

import java.util.ArrayDeque;
import java.util.Arrays;

/** Small jitter buffer for 24 kHz, 16-bit mono PCM. Times supplied by a monotonic clock. */
final class VoicePlaybackBuffer {
    static final int PRIME_BYTES = 5_760; // 120 ms at 24 kHz
    static final long MAX_PRIME_WAIT_MS = 180;
    private static final int MAX_BYTES = 384_000;
    private static final int MAX_PACKETS = 256;

    enum Kind { AUDIO, FLUSH, END_TURN }
    record Packet(Kind kind, byte[] bytes, long epoch, long arrivedMs, Runnable delivered) {}

    private final ArrayDeque<Packet> packets = new ArrayDeque<>();
    private int bytes;
    private long epoch;
    private boolean priming = true;
    private boolean turnHasAudio;

    synchronized boolean offer(byte[] pcm, long now) {
        if (pcm.length == 0 || (pcm.length & 1) != 0 || pcm.length > MAX_BYTES - bytes
                || packets.size() >= MAX_PACKETS) return false;
        packets.addLast(new Packet(Kind.AUDIO, pcm, epoch, now, null));
        bytes += pcm.length;
        turnHasAudio = true;
        notifyAll();
        return true;
    }

    /** Atomically enqueue the entire verified turn; never play a partially admitted reply. */
    synchronized boolean offerTurn(java.util.List<byte[]> audio,long now,Runnable delivered){
        if(audio.isEmpty()||audio.size()>=MAX_PACKETS-packets.size())return false;
        int total=0;
        for(byte[] pcm:audio){
            if(pcm.length==0||(pcm.length&1)!=0||pcm.length>MAX_BYTES-bytes-total)return false;
            total+=pcm.length;
        }
        for(byte[] pcm:audio)packets.addLast(new Packet(Kind.AUDIO,pcm,epoch,now,null));
        bytes+=total;
        packets.addLast(new Packet(Kind.END_TURN,null,epoch,0,delivered));
        turnHasAudio=false;
        notifyAll();
        return true;
    }

    synchronized void endTurn() {
        if (!turnHasAudio) return;
        turnHasAudio = false;
        packets.addLast(new Packet(Kind.END_TURN, null, epoch, 0, null));
        notifyAll();
    }

    synchronized void interrupt() {
        clear();
        packets.addLast(new Packet(Kind.FLUSH, null, epoch, 0, null));
        notifyAll();
    }

    synchronized void clear() {
        ++epoch;
        for (Packet p : packets) if (p.bytes != null) Arrays.fill(p.bytes, (byte) 0);
        packets.clear();
        bytes = 0;
        turnHasAudio = false;
        notifyAll();
        priming = true;
    }

    synchronized boolean isCurrent(Packet packet) { return packet.epoch == epoch; }

    synchronized void reprime() { priming = true; }

    synchronized Packet awaitPacket(java.util.function.LongSupplier clock) throws InterruptedException {
        Packet packet = poll(clock.getAsLong());
        if (packet == null) {
            wait(packets.isEmpty() ? 60 : 15);
            packet = poll(clock.getAsLong());
        }
        return packet;
    }

    synchronized Packet poll(long now) {
        Packet first = packets.peekFirst();
        if (first == null) return null;
        if (first.kind == Kind.AUDIO && priming && now - first.arrivedMs < MAX_PRIME_WAIT_MS) {
            int ready = 0;
            boolean complete = false;
            for (Packet p : packets) {
                if (p.kind == Kind.END_TURN) { complete = true; break; }
                if (p.kind == Kind.AUDIO && (ready += p.bytes.length) >= PRIME_BYTES) break;
            }
            if (ready < PRIME_BYTES && !complete) return null;
        }
        packets.removeFirst();
        if (first.kind == Kind.AUDIO) {
            bytes -= first.bytes.length;
            priming = false;
        } else {
            priming = true;
        }
        return first;
    }
}
