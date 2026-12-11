package com.pingmee.app.feature.voice;

import java.util.ArrayDeque;

/** Bounded single-flight replies. Only the matching completion can start the next phrase. */
final class ReminderReplyQueue<T> {
    record Entry<T>(long id, T value) {}
    private static final int MAX_WAITING=6;
    private final ArrayDeque<Entry<T>> waiting=new ArrayDeque<>();
    private Entry<T> active;
    private long sequence;

    boolean offer(T value) {
        if(waiting.size()>=MAX_WAITING) return false;
        waiting.addLast(new Entry<>(++sequence,value));
        return true;
    }

    Entry<T> startNext() {
        if(active!=null) return null;
        active=waiting.pollFirst();
        return active;
    }

    boolean finish(long id) {
        if(active==null||active.id()!=id) return false;
        active=null;
        return true;
    }

    boolean busy() { return active!=null||!waiting.isEmpty(); }
    void clear() { active=null;waiting.clear(); }
}
