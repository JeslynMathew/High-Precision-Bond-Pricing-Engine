package com.yubi.pricing.daycount;

import com.yubi.pricing.math.BigMath;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/** Day-count fraction conventions. All results are exact-ratio BigDecimals (50 digits). */
public enum DayCount {
    THIRTY_360_US("30/360"),
    THIRTY_E_360("30E/360"),
    ACT_360("ACT/360"),
    ACT_365F("ACT/365"),
    ACT_ACT_ISDA("ACT/ACT-ISDA"),
    ACT_ACT_ICMA("ACT/ACT");

    private final String code;

    DayCount(String code) { this.code = code; }

    public String code() { return code; }

    public static DayCount parse(String s) {
        if (s == null) throw new IllegalArgumentException("dayCount is required");
        String n = s.trim().toUpperCase(Locale.ROOT).replace(" ", "");
        for (DayCount d : values()) {
            if (d.code.equals(n) || d.name().equals(n)) return d;
        }
        throw new IllegalArgumentException("Unknown day count convention: " + s);
    }

    /**
     * @param refStart/refEnd the regular coupon period containing [start,end] (ACT/ACT ICMA only)
     * @param freq coupons per year (ACT/ACT ICMA only)
     */
    public BigDecimal fraction(LocalDate start, LocalDate end, LocalDate refStart, LocalDate refEnd, int freq) {
        if (end.isBefore(start)) throw new IllegalArgumentException("end " + end + " before start " + start);
        return switch (this) {
            case THIRTY_360_US -> div(days30360Us(start, end), 360);
            case THIRTY_E_360 -> div(days30E360(start, end), 360);
            case ACT_360 -> div(actual(start, end), 360);
            case ACT_365F -> div(actual(start, end), 365);
            case ACT_ACT_ISDA -> isda(start, end);
            case ACT_ACT_ICMA -> {
                if (refStart == null || refEnd == null) {
                    throw new IllegalArgumentException("ACT/ACT requires a reference period");
                }
                yield BigDecimal.valueOf(actual(start, end))
                        .divide(BigDecimal.valueOf(freq).multiply(BigDecimal.valueOf(actual(refStart, refEnd))), BigMath.MC);
            }
        };
    }

    public BigDecimal fraction(LocalDate start, LocalDate end) {
        return fraction(start, end, null, null, 0);
    }

    private static long actual(LocalDate a, LocalDate b) { return ChronoUnit.DAYS.between(a, b); }

    private static BigDecimal div(long n, long d) {
        return BigDecimal.valueOf(n).divide(BigDecimal.valueOf(d), BigMath.MC);
    }

    private static boolean lastDayOfFeb(LocalDate d) {
        return d.getMonthValue() == 2 && d.getDayOfMonth() == d.lengthOfMonth();
    }

    /** ISDA "30/360 bond basis (US)" incl. end-of-February rules. */
    private static long days30360Us(LocalDate s, LocalDate e) {
        int d1 = s.getDayOfMonth();
        int d2 = e.getDayOfMonth();
        boolean s28 = lastDayOfFeb(s);
        boolean e28 = lastDayOfFeb(e);
        if (s28 && e28) d2 = 30;
        if (s28) d1 = 30;
        if (d2 == 31 && d1 >= 30) d2 = 30;
        if (d1 == 31) d1 = 30;
        return 360L * (e.getYear() - s.getYear()) + 30L * (e.getMonthValue() - s.getMonthValue()) + (d2 - d1);
    }

    private static long days30E360(LocalDate s, LocalDate e) {
        int d1 = Math.min(s.getDayOfMonth(), 30);
        int d2 = Math.min(e.getDayOfMonth(), 30);
        return 360L * (e.getYear() - s.getYear()) + 30L * (e.getMonthValue() - s.getMonthValue()) + (d2 - d1);
    }

    private static BigDecimal isda(LocalDate s, LocalDate e) {
        int y1 = s.getYear();
        int y2 = e.getYear();
        if (y1 == y2) return div(actual(s, e), Year.of(y1).length());
        BigDecimal first = div(actual(s, LocalDate.of(y1 + 1, 1, 1)), Year.of(y1).length());
        BigDecimal last = div(actual(LocalDate.of(y2, 1, 1), e), Year.of(y2).length());
        return first.add(last).add(BigDecimal.valueOf(y2 - y1 - 1L));
    }
}
