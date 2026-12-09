package com.pingmee.app.feature.reminder.backup;

/** Guards snapshot requests against paused, switched or changed local state. */
public final class BackupSnapshotPolicy {
    private BackupSnapshotPolicy() {}
    public static boolean allowed(String owner,String current,String bound,boolean enabled,
                                  String capturedGeneration,String currentGeneration,boolean cancelled) {
        return !cancelled && owner!=null && !owner.isEmpty() && owner.equals(current)
            && owner.equals(bound) && enabled && capturedGeneration!=null
            && capturedGeneration.equals(currentGeneration);
    }
    public static boolean restoreAllowed(String owner,String current,String consent,boolean cancelled) {
        return !cancelled && owner!=null && !owner.isEmpty() && owner.equals(current) && owner.equals(consent);
    }
}
