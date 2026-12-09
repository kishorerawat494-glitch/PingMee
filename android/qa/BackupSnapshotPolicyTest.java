import com.pingmee.app.feature.reminder.backup.BackupSnapshotPolicy;
public class BackupSnapshotPolicyTest {
    static int count=0;
    static void check(boolean condition){if(!condition)throw new AssertionError("Case "+(count+1));count++;}
    public static void main(String[] args){
        check(BackupSnapshotPolicy.allowed("A","A","A",true,"1","1",false));
        check(!BackupSnapshotPolicy.allowed("A","B","A",true,"1","1",false));
        check(!BackupSnapshotPolicy.allowed("A","A","B",true,"1","1",false));
        check(!BackupSnapshotPolicy.allowed("A","A","A",false,"1","1",false));
        check(!BackupSnapshotPolicy.allowed("A","A","A",true,"1","2",false));
        check(!BackupSnapshotPolicy.allowed("A","A","A",true,"1","1",true));
        check(!BackupSnapshotPolicy.allowed("","","",true,"1","1",false));
        check(!BackupSnapshotPolicy.allowed(null,"A","A",true,"1","1",false));
        check(!BackupSnapshotPolicy.allowed("A","A","A",true,null,null,false));
        check(BackupSnapshotPolicy.restoreAllowed("A","A","A",false));
        check(!BackupSnapshotPolicy.restoreAllowed("A","A","",false));
        check(!BackupSnapshotPolicy.restoreAllowed("A","B","A",false));
        check(!BackupSnapshotPolicy.restoreAllowed("A","A","B",false));
        check(!BackupSnapshotPolicy.restoreAllowed("A","A","A",true));
        check(!BackupSnapshotPolicy.restoreAllowed("","","",false));
        System.out.println("PASS "+count+" backup snapshot policy cases");
    }
}
