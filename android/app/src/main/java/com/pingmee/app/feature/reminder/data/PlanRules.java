package com.pingmee.app.feature.reminder.data;
import java.time.*;
import com.pingmee.app.feature.reminder.model.ReminderWireRules;
import java.time.temporal.ChronoUnit;

public final class PlanRules {
    private PlanRules(){}
    public static boolean sameWallTime(long epoch,String zone,LocalDateTime value){
        return Instant.ofEpochMilli(epoch).atZone(ReminderWireRules.storedZone(zone)).toLocalDateTime()
            .truncatedTo(ChronoUnit.MINUTES).equals(value);
    }
    public static long eventAlert(long anchor,int days,String zone,long after,boolean annual){
        ZoneId z=ReminderWireRules.storedZone(zone);
        LocalDateTime base=Instant.ofEpochMilli(anchor).atZone(z).toLocalDateTime();
        if(!annual)return base.minusDays(days).atZone(z).toInstant().toEpochMilli();
        int start=Math.max(0,Instant.ofEpochMilli(after).atZone(z).getYear()-base.getYear()-1);
        for(int n=start;n<=start+4;n++){
            long at=base.plusYears(n).minusDays(days).atZone(z).toInstant().toEpochMilli();
            if(at>after)return at;
        }
        throw new IllegalStateException("Could not calculate annual event");
    }
    public static long next(long anchor,String repeat,String zone,long cutoff){
        if(repeat.equals("Once"))return -1;
        ZoneId z=ReminderWireRules.storedZone(zone);
        ZonedDateTime a=Instant.ofEpochMilli(anchor).atZone(z);
        LocalDateTime base=a.toLocalDateTime(), after=Instant.ofEpochMilli(cutoff).atZone(z).toLocalDateTime();
        long start=switch(repeat){
            case "Daily" -> ChronoUnit.DAYS.between(base.toLocalDate(),after.toLocalDate());
            case "Weekly" -> ChronoUnit.WEEKS.between(base.toLocalDate(),after.toLocalDate());
            case "Monthly" -> ChronoUnit.MONTHS.between(YearMonth.from(base),YearMonth.from(after));
            case "Yearly" -> after.getYear()-base.getYear();
            default -> throw new IllegalArgumentException("Invalid repeat");
        };
        for(long k=Math.max(0,start-1);k<=Math.max(0,start)+4;k++){
            LocalDateTime next=switch(repeat){
                case "Daily" -> base.plusDays(k);
                case "Weekly" -> base.plusWeeks(k);
                case "Monthly" -> base.plusMonths(k);
                default -> base.plusYears(k);
            };
            long ms=next.atZone(z).toInstant().toEpochMilli();
            if(ms>cutoff)return ms;
        }
        throw new IllegalStateException("Could not advance recurrence");
    }
}
