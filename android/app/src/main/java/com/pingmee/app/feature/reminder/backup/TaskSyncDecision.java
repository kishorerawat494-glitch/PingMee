package com.pingmee.app.feature.reminder.backup;

import java.util.Objects;

/** Merge per stable task ID. An acknowledged server revision is the write precondition. */
public final class TaskSyncDecision {
    public enum Action { KEEP, SAVE, DELETE, CONFLICT }
    private TaskSyncDecision() {}
    public static Action decide(String local,String cloud,String baseline,long expected,long remoteRevision){
        if(Objects.equals(local,cloud)||Objects.equals(local,baseline))return Action.KEEP;
        if(expected!=remoteRevision||!Objects.equals(cloud,baseline))return Action.CONFLICT;
        return local==null?Action.DELETE:Action.SAVE;
    }
}
