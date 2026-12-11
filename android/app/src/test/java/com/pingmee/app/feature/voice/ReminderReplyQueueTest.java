package com.pingmee.app.feature.voice;

import org.junit.Test;
import static org.junit.Assert.*;

public class ReminderReplyQueueTest {
    @Test public void secondPhraseCannotCutOffActivePhrase() {
        var q=new ReminderReplyQueue<String>();
        assertTrue(q.offer("complete first sentence"));
        var first=q.startNext();
        assertTrue(q.offer("second sentence"));
        assertNull(q.startNext());
        assertTrue(q.finish(first.id()));
        assertEquals("second sentence",q.startNext().value());
    }

    @Test public void staleCallbackCannotFinishTheNextPhrase() {
        var q=new ReminderReplyQueue<String>();
        q.offer("old");q.offer("new");
        var old=q.startNext();assertTrue(q.finish(old.id()));
        var next=q.startNext();assertFalse(q.finish(old.id()));
        assertTrue(q.busy());assertTrue(q.finish(next.id()));
        assertFalse(q.busy());
    }

    @Test public void closeDiscardsActiveAndQueuedAndRejectsLateCallback() {
        var q=new ReminderReplyQueue<String>();
        q.offer("first");q.offer("queued");
        var first=q.startNext();q.clear();
        assertFalse(q.busy());assertNull(q.startNext());assertFalse(q.finish(first.id()));
    }

    @Test public void excessRepliesDoNotEvictEarlierConfirmations() {
        var q=new ReminderReplyQueue<String>();
        for(int i=0;i<6;i++)assertTrue(q.offer("reply "+i));
        assertFalse(q.offer("excess"));assertEquals("reply 0",q.startNext().value());
    }
}
