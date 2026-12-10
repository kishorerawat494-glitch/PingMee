import com.pingmee.app.ui.data.ExpenseValues;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.DateTimeException;
import java.util.Currency;
import java.util.Locale;

public class ExpenseValuesSmoke {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        check(ExpenseValues.parseInput("120,50", Locale.FRANCE).compareTo(new BigDecimal("120.50")) == 0);
        check(ExpenseValues.parseInput("3,125", Locale.GERMANY).compareTo(new BigDecimal("3.125")) == 0);
        check(ExpenseValues.parseInput("١٢٫٥٠", Locale.forLanguageTag("ar-EG"))
            .compareTo(new BigDecimal("12.50")) == 0);
        check(ExpenseValues.parseInput("1,200", Locale.US) == null);
        check(ExpenseValues.parseInput("12.0001", Locale.US) == null);
        check(ExpenseValues.parseInput("10000000", Locale.US) == null);
        check(ExpenseValues.parseInput("12USD", Locale.US) == null);
        check(ExpenseValues.parseInput("-1", Locale.US) == null);
        check(ExpenseValues.storedDate("2024-02-29").equals(LocalDate.of(2024, 2, 29)));
        try { ExpenseValues.storedDate("2025-02-29"); throw new AssertionError(); }
        catch (DateTimeException expected) {}
        try { ExpenseValues.storedDate("2200-01-01"); throw new AssertionError(); }
        catch (IllegalArgumentException expected) {}
        check(ExpenseValues.currency("INR").equals(Currency.getInstance("INR")));
        check(ExpenseValues.currency("XXX") == null);
        check(ExpenseValues.currency("bogus") == null);
        check(ExpenseValues.currency(null) == null);
        check("0.125".equals(ExpenseValues.displayAmount(new BigDecimal("0.125"), null, Locale.US, false)));
        check(!ExpenseValues.displayAmount(BigDecimal.ONE, Currency.getInstance("USD"), Locale.US, false)
            .equals(ExpenseValues.displayAmount(BigDecimal.ONE, Currency.getInstance("EUR"), Locale.US, false)));
        System.out.println("ExpenseValuesSmoke PASS: 17 exact amount, date, currency and locale checks");
    }
}
