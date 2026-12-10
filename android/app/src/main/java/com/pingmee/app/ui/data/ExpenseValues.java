package com.pingmee.app.ui.data;
import java.math.BigDecimal;
import java.text.*;
import java.time.LocalDate;
import java.util.*;

public final class ExpenseValues {
    private static final BigDecimal LIMIT = new BigDecimal("9999999");
    private ExpenseValues() {}

    public static boolean validAmount(BigDecimal amount) {
        return amount != null && amount.signum() > 0 && amount.compareTo(LIMIT) <= 0
            && amount.stripTrailingZeros().scale() <= 3;
    }

    public static BigDecimal parseInput(String value, Locale locale) {
        if (value == null || value.length() > 48) return null;
        String text = value.trim();
        NumberFormat number = NumberFormat.getNumberInstance(locale);
        if (!(number instanceof DecimalFormat decimal)) return null;
        decimal.setParseBigDecimal(true);
        decimal.setGroupingUsed(false);
        ParsePosition position = new ParsePosition(0);
        Number parsed = decimal.parse(text, position);
        return parsed instanceof BigDecimal amount && position.getIndex() == text.length() && validAmount(amount)
            ? amount : null;
    }

    public static LocalDate storedDate(String value) {
        if (value == null || !value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))
            throw new IllegalArgumentException("Invalid expense date");
        LocalDate date = LocalDate.parse(value);
        if (date.getYear() < 1900 || date.getYear() > 2100)
            throw new IllegalArgumentException("Expense date outside supported date-picker range");
        return date;
    }

    public static Currency currency(String code) {
        if (code == null || !code.matches("[A-Z]{3}")) return null;
        try {
            Currency currency = Currency.getInstance(code);
            return currency.getDefaultFractionDigits() >= 0 ? currency : null;
        } catch (IllegalArgumentException unsupported) {
            return null;
        }
    }

    public static String displayAmount(BigDecimal amount, Currency currency, Locale locale, boolean input) {
        NumberFormat format = input || currency == null
            ? NumberFormat.getNumberInstance(locale) : NumberFormat.getCurrencyInstance(locale);
        if (currency != null && !input) format.setCurrency(currency);
        format.setGroupingUsed(!input);
        format.setMinimumFractionDigits(input || currency == null ? 0 : currency.getDefaultFractionDigits());
        format.setMaximumFractionDigits(currency == null || input ? 3 : Math.max(3, currency.getDefaultFractionDigits()));
        return format.format(amount);
    }
}
