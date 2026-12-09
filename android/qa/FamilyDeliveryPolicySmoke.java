import com.pingmee.app.feature.family.alarm.FamilyDeliveryPolicy;
import java.util.Map;
public final class FamilyDeliveryPolicySmoke {
    private static int count;
    private static void check(boolean b){if(!b)throw new AssertionError("case "+(count+1));count++;}
    public static void main(String[] args){
        String a="12345678-1234-1234-1234-123456789abc", b="22345678-1234-1234-1234-123456789abc";
        check(FamilyDeliveryPolicy.owned(a,a));check(!FamilyDeliveryPolicy.owned(a,b));
        check(!FamilyDeliveryPolicy.owned("",""));check(!FamilyDeliveryPolicy.owned(a,""));
        check(!FamilyDeliveryPolicy.owned(null,a));check(!FamilyDeliveryPolicy.owned("bad","bad"));
        check(FamilyDeliveryPolicy.key("a".repeat(64)));check(!FamilyDeliveryPolicy.key("a".repeat(63)));
        check(!FamilyDeliveryPolicy.key("../"));check(!FamilyDeliveryPolicy.key(null));
        check(FamilyDeliveryPolicy.signal(Map.of("type","family_sync")));check(!FamilyDeliveryPolicy.signal(Map.of("type","task")));
        check(!FamilyDeliveryPolicy.signal(Map.of("title","private")));check(!FamilyDeliveryPolicy.signal(null));
        System.out.println(count+" family delivery policy checks passed");
    }
}
