import com.pingmee.app.feature.family.alarm.FamilyDeliveryPolicy;
import java.util.Map;
public class FamilyDeliveryPolicyTest {
 static int count;
 static void check(boolean result){if(!result)throw new AssertionError("case "+(count+1));count++;}
 public static void main(String[] args){
 String a="11111111-1111-4111-8111-111111111111",b="22222222-2222-4222-8222-222222222222";
 check(FamilyDeliveryPolicy.sameOccurrence(a,a,100,100));
 check(!FamilyDeliveryPolicy.sameOccurrence(a,b,100,100));
 check(!FamilyDeliveryPolicy.sameOccurrence(a,a,100,101));
 check(!FamilyDeliveryPolicy.sameOccurrence(a,"",100,100));
 check(!FamilyDeliveryPolicy.sameOccurrence(null,a,100,100));
 check(!FamilyDeliveryPolicy.sameOccurrence(a,a,0,0));
 check(!FamilyDeliveryPolicy.sameOccurrence(a,a,-1,-1));
 check(!FamilyDeliveryPolicy.shouldDeliver(99,100,false));
 check(FamilyDeliveryPolicy.shouldDeliver(100,100,false));
 check(FamilyDeliveryPolicy.shouldDeliver(200,100,false));
 check(!FamilyDeliveryPolicy.shouldDeliver(200,100,true));
 check(!FamilyDeliveryPolicy.shouldDeliver(50,100,true));
 check(!FamilyDeliveryPolicy.shouldDeliver(200,0,false));
 check(FamilyDeliveryPolicy.signal(Map.of("type","family_sync")));
 check(!FamilyDeliveryPolicy.signal(Map.of("type","other")));
 check(!FamilyDeliveryPolicy.signal(null));
 check(FamilyDeliveryPolicy.key("a".repeat(64)));
 check(!FamilyDeliveryPolicy.key("a".repeat(63)));
 System.out.println(count+" policy assertions PASS");
 }
}
