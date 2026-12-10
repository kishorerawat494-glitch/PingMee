import com.pingmee.app.feature.reminder.model.ReminderOrder;
import com.pingmee.app.feature.voice.VoiceBatchRules;
import java.util.Comparator;
import java.util.List;

final class ReminderOverlapSmoke {
    record Entry(long id, String title, String category, String priority) {}
    private static final long SLOT = 1893517200000L;
    static void require(boolean valid,String message){if(!valid)throw new AssertionError(message);}
    static void validate(List<String> names,List<String> categories){
        VoiceBatchRules.validateStorage(names,List.of(SLOT,SLOT),List.of("",""),"Asia/Kolkata",
            List.of("Once","Once"),List.of("Normal","Normal"),categories,0);
    }
    public static void main(String[] args){
        validate(List.of("Take medicine","Call Rahul"),List.of("Health","Personal"));
        validate(List.of("Call Rahul","Call Rohan"),List.of("Personal","Personal"));
        validate(List.of("Call Rahul","Call Rahul"),List.of("Personal","Work"));
        try {validate(List.of("Call  Rahul","call rahul"),List.of("Personal","Personal")); throw new AssertionError("exact duplicate was accepted");}
        catch(IllegalArgumentException expected){require("Duplicate reminder".equals(expected.getMessage()),"wrong rejection");}
        require(!ReminderOrder.key(SLOT,"Call Rahul","Personal").equals(ReminderOrder.key(SLOT+60_000,"Call Rahul","Personal")),"different times must not collide");
        var reversedDelivery=List.of(new Entry(4,"Call Rahul","Personal","Normal"),new Entry(3,"Submit form","Work","Urgent"),new Entry(9,"Take medicine","Health","Normal"));
        var order=reversedDelivery.stream().sorted(Comparator.comparingInt((Entry e)->ReminderOrder.rank(e.category(),e.priority())).thenComparingLong(Entry::id)).map(Entry::title).toList();
        require(order.equals(List.of("Take medicine","Submit form","Call Rahul")), "health must lead even when call was delivered first");
        require(ReminderOrder.rank("Health","Urgent")<ReminderOrder.rank("Health","Normal"),"explicit priority within Health");
        System.out.println("7 same-time category, duplicate and priority checks passed");
    }
}
