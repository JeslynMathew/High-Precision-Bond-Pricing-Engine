package com.yubi.pricing.data;

import com.yubi.pricing.calendar.BusinessDayConvention;
import com.yubi.pricing.daycount.DayCount;
import com.yubi.pricing.model.Bond;
import com.yubi.pricing.model.PricingRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/** Deterministic (seeded) random bond universe: every convention, stubs, month-ends, zero coupons. */
public final class SyntheticData {
    private static final int[] FREQS = {1, 2, 4, 12};
    private static final long[] FACES = {100, 1_000, 100_000, 1_000_000};
    private static final DayCount[] DCS = DayCount.values();
    private static final BusinessDayConvention[] BDCS = BusinessDayConvention.values();

    private SyntheticData() {}

    public static List<PricingRequest> generate(int n, long seed) {
        SplittableRandom r = new SplittableRandom(seed);
        List<PricingRequest> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            LocalDate issue = LocalDate.of(2012, 1, 1).plusDays(r.nextInt(365 * 13));
            LocalDate maturity = issue.plusMonths(6 + r.nextInt(355)).plusDays(r.nextInt(28));
            long span = java.time.temporal.ChronoUnit.DAYS.between(issue, maturity);
            LocalDate settle = issue.plusDays(r.nextLong(span));
            BigDecimal coupon = r.nextInt(8) == 0 ? BigDecimal.ZERO : BigDecimal.valueOf(r.nextInt(1501), 4);
            BigDecimal y = BigDecimal.valueOf(50 + r.nextInt(1950), 4);
            Bond b = new Bond("SYN-" + i, BigDecimal.valueOf(FACES[r.nextInt(FACES.length)]), coupon,
                    FREQS[r.nextInt(FREQS.length)], issue, maturity, DCS[r.nextInt(DCS.length)],
                    BDCS[r.nextInt(BDCS.length)], BigDecimal.valueOf(100));
            out.add(new PricingRequest(b, settle, y, null));
        }
        return out;
    }
}
