package com.pingmee.app.feature.reminder.data;

/** Pure orchestration shared by foreground and persistent job. */
public final class PersonalSyncCycle {
    private PersonalSyncCycle() {}
    public interface Port {
        boolean current();
        boolean restore() throws Exception;
        Drain drain() throws Exception;
    }
    public record Drain(int acknowledged, boolean retry, boolean conflict) {}
    public enum Outcome { CANCELLED, RETRY, CONFLICT, SYNCED }
    public static Outcome run(Port p) {
        try {
            if (!p.current()) return Outcome.CANCELLED;
            if (!p.restore()) return p.current()?Outcome.RETRY:Outcome.CANCELLED;
            if (!p.current()) return Outcome.CANCELLED;
            Drain d=p.drain();
            if (!p.current()) return Outcome.CANCELLED;
            if (d.acknowledged()>0 || d.conflict()) {
                if (!p.restore()) return p.current()?Outcome.RETRY:Outcome.CANCELLED;
                if (!p.current()) return Outcome.CANCELLED;
            }
            if (d.retry()) return Outcome.RETRY;
            return d.conflict()?Outcome.CONFLICT:Outcome.SYNCED;
        } catch(Exception ex) { return p.current()?Outcome.RETRY:Outcome.CANCELLED; }
    }
}
