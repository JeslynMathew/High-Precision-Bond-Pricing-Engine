package com.yubi.pricing.schedule;

import com.yubi.pricing.calendar.HolidayCalendar;
import com.yubi.pricing.math.BigMath;
import com.yubi.pricing.model.Bond;
import com.yubi.pricing.model.CashFlow;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Builds the coupon schedule backwards from maturity (so the stub, if any, is a short first period),
 * always deriving each date from maturity itself to avoid month-end drift.
 * Regular coupons are face*rate/f; only a stub first period uses the day-count fraction.
 */
public final class ScheduleGenerator {
    private ScheduleGenerator() {}

    public static List<CashFlow> generate(Bond b, HolidayCalendar cal) {
        int step = 12 / b.frequency();
        boolean eom = b.maturityDate().getDayOfMonth() == b.maturityDate().lengthOfMonth();

        List<LocalDate> ends = new ArrayList<>();
        ends.add(b.maturityDate());
        LocalDate notionalStart;
        int i = 1;
        while (true) {
            LocalDate prev = anchor(b.maturityDate(), (long) step * i, eom);
            if (!prev.isAfter(b.issueDate())) {
                notionalStart = prev;
                break;
            }
            ends.add(prev);
            i++;
        }
        Collections.reverse(ends);

        BigDecimal redemption = b.face().multiply(b.redemptionPct(), BigMath.MC)
                .divide(BigDecimal.valueOf(100), BigMath.MC);
        BigDecimal faceTimesRate = b.face().multiply(b.couponRate(), BigMath.MC);

        List<CashFlow> out = new ArrayList<>(ends.size());
        for (int k = 0; k < ends.size(); k++) {
            LocalDate end = ends.get(k);
            LocalDate refStart = k == 0 ? notionalStart : ends.get(k - 1);
            LocalDate accStart = k == 0 ? b.issueDate() : ends.get(k - 1);
            // Regular period => fixed term-sheet coupon face*rate/f (market practice; a 28-day Feb period under
            // 30/360 US must not shrink the coupon). Stub period => proportional to the day-count fraction.
            boolean regular = accStart.equals(refStart);
            BigDecimal interest = regular
                    ? faceTimesRate.divide(BigDecimal.valueOf(b.frequency()), BigMath.MC)
                    : faceTimesRate.multiply(b.dayCount().fraction(accStart, end, refStart, end, b.frequency()), BigMath.MC);
            BigDecimal principal = k == ends.size() - 1 ? redemption : BigDecimal.ZERO;
            out.add(new CashFlow(b.bdc().adjust(end, cal), accStart, end, refStart, end, interest, principal));
        }
        return List.copyOf(out);
    }

    private static LocalDate anchor(LocalDate maturity, long months, boolean eom) {
        LocalDate d = maturity.minusMonths(months);
        return eom ? d.withDayOfMonth(d.lengthOfMonth()) : d;
    }
}
