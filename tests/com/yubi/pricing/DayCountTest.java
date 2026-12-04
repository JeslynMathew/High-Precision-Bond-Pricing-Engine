package com.yubi.pricing;

import static com.yubi.testkit.Assert.close;
import static com.yubi.testkit.Assert.eq;
import static com.yubi.testkit.Assert.throwsOf;

import com.yubi.pricing.daycount.DayCount;
import com.yubi.testkit.Test;
import java.math.BigDecimal;
import java.time.LocalDate;

public class DayCountTest {
    private static LocalDate d(String s) { return LocalDate.parse(s); }

    @Test
    public void thirty360_quarterYear() {
        close(DayCount.THIRTY_360_US.fraction(d("2007-11-15"), d("2008-02-15")), "0.25", "1e-40", "90/360");
    }

    @Test
    public void thirty360_endOfFebruaryRules() {
        // Feb 29 (leap, last day) -> Mar 31: D1=30, D2=31->30  => 30 days
        close(DayCount.THIRTY_360_US.fraction(d("2024-02-29"), d("2024-03-31")), "0.0833333333333333333333333333", "1e-20", "feb-eom start");
        // both last day of Feb, one year apart => exactly 1.0
        close(DayCount.THIRTY_360_US.fraction(d("2023-02-28"), d("2024-02-29")), "1", "1e-40", "feb-eom both");
        // 31st -> 31st stays 30/30 only when start >= 30
        close(DayCount.THIRTY_360_US.fraction(d("2024-01-31"), d("2024-03-31")), "0.1666666666666666666666666667", "1e-20", "31->31");
        // start on 30th, end on 31st => end becomes 30
        close(DayCount.THIRTY_360_US.fraction(d("2024-01-30"), d("2024-03-31")), "0.1666666666666666666666666667", "1e-20", "30->31");
        // start on 15th, end on 31st => end stays 31 (US rule) -> 76 days
        close(DayCount.THIRTY_360_US.fraction(d("2024-01-15"), d("2024-03-31")), "0.2111111111111111111111111111", "1e-20", "15->31");
    }

    @Test
    public void thirtyE360_capsBothAt30() {
        close(DayCount.THIRTY_E_360.fraction(d("2024-01-15"), d("2024-03-31")), "0.2083333333333333333333333333", "1e-20", "30E 75 days");
    }

    @Test
    public void actual_conventions() {
        close(DayCount.ACT_360.fraction(d("2024-01-01"), d("2024-07-01")), "0.5055555555555555555555555556", "1e-20", "182/360");
        close(DayCount.ACT_365F.fraction(d("2024-01-01"), d("2025-01-01")), "1.0027397260273972602739726027", "1e-20", "366/365");
    }

    @Test
    public void actActIsda_fullCalendarYearIsExactlyOne() {
        close(DayCount.ACT_ACT_ISDA.fraction(d("2024-01-01"), d("2025-01-01")), "1", "1e-40", "leap year");
        close(DayCount.ACT_ACT_ISDA.fraction(d("2023-01-01"), d("2025-01-01")), "2", "1e-40", "two years");
        // 2024-07-01 -> 2025-01-31 : 184 days left in leap 2024 (366-day year) + 30 days into 2025 (365-day year)
        BigDecimal expected = BigDecimal.valueOf(184).divide(BigDecimal.valueOf(366), new java.math.MathContext(50))
                .add(BigDecimal.valueOf(30).divide(BigDecimal.valueOf(365), new java.math.MathContext(50)));
        close(DayCount.ACT_ACT_ISDA.fraction(d("2024-07-01"), d("2025-01-31")), expected.toPlainString(), "1e-40", "boundary split");
    }

    @Test
    public void actActIcma_regularPeriodIsOneOverFrequency() {
        close(DayCount.ACT_ACT_ICMA.fraction(d("2024-01-15"), d("2024-07-15"), d("2024-01-15"), d("2024-07-15"), 2), "0.5", "1e-40", "semi");
        close(DayCount.ACT_ACT_ICMA.fraction(d("2024-01-15"), d("2024-04-15"), d("2024-01-15"), d("2024-07-15"), 2),
                BigDecimal.valueOf(91).divide(BigDecimal.valueOf(364), new java.math.MathContext(50)).toPlainString(), "1e-40", "partial");
    }

    @Test
    public void rejectsBadInput() {
        throwsOf(IllegalArgumentException.class, () -> DayCount.ACT_360.fraction(d("2024-02-01"), d("2024-01-01")), "reversed dates");
        throwsOf(IllegalArgumentException.class, () -> DayCount.ACT_ACT_ICMA.fraction(d("2024-01-01"), d("2024-02-01")), "missing ref period");
        throwsOf(IllegalArgumentException.class, () -> DayCount.parse("ACT/999"), "unknown convention");
        eq(DayCount.THIRTY_360_US, DayCount.parse(" 30/360 "), "parse tolerant of whitespace");
    }
}
