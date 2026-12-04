package com.yubi.pricing;

import static com.yubi.testkit.Assert.close;
import static com.yubi.testkit.Assert.eq;
import static com.yubi.testkit.Assert.isTrue;

import com.yubi.pricing.calendar.BusinessDayConvention;
import com.yubi.pricing.calendar.HolidayCalendar;
import com.yubi.pricing.daycount.DayCount;
import com.yubi.pricing.data.SyntheticData;
import com.yubi.pricing.model.Bond;
import com.yubi.pricing.model.CashFlow;
import com.yubi.pricing.model.PricingRequest;
import com.yubi.pricing.schedule.ScheduleGenerator;
import com.yubi.testkit.Test;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

public class ScheduleTest {
    private final HolidayCalendar cal = HolidayCalendar.WEEKENDS_ONLY;

    @Test
    public void regularBond_hasExpectedShapeAndTotals() {
        Bond b = Fixtures.bond("B", "1000000", "0.075", 2, "2020-01-15", "2030-01-15", DayCount.THIRTY_360_US, BusinessDayConvention.NONE);
        List<CashFlow> cf = ScheduleGenerator.generate(b, cal);
        eq(20, cf.size(), "20 semiannual periods");
        BigDecimal interest = cf.stream().map(CashFlow::interest).reduce(BigDecimal.ZERO, BigDecimal::add);
        close(interest, "750000", "1e-25", "sum of coupons = face * rate * years");
        close(cf.get(19).principal(), "1000000", "0", "principal repaid once, at maturity");
        eq(0, cf.get(0).principal().signum(), "no early principal");
        close(cf.get(0).interest(), "37500", "1e-25", "each coupon = face*rate/2");
    }

    @Test
    public void stubPeriod_firstCouponIsShort() {
        Bond b = Fixtures.bond("S", "100", "0.08", 2, "2020-03-10", "2025-01-15", DayCount.THIRTY_360_US, BusinessDayConvention.NONE);
        List<CashFlow> cf = ScheduleGenerator.generate(b, cal);
        eq(LocalDate.parse("2020-03-10"), cf.get(0).accrualStart(), "first period starts at issue");
        eq(LocalDate.parse("2020-07-15"), cf.get(0).accrualEnd(), "first coupon date");
        isTrue(cf.get(0).interest().compareTo(cf.get(1).interest()) < 0, "stub coupon smaller than regular coupon");
        close(cf.get(1).interest(), "4", "1e-25", "regular coupon");
    }

    @Test
    public void endOfMonthMaturity_snapsToMonthEnds() {
        Bond b = Fixtures.bond("E", "100", "0.06", 2, "2021-08-31", "2031-02-28", DayCount.THIRTY_360_US, BusinessDayConvention.NONE);
        List<CashFlow> cf = ScheduleGenerator.generate(b, cal);
        for (CashFlow c : cf) {
            isTrue(c.accrualEnd().getDayOfMonth() == c.accrualEnd().lengthOfMonth(), "coupon date is month-end: " + c.accrualEnd());
        }
    }

    @Test
    public void businessDayAdjustment_neverLandsOnWeekend_andModifiedFollowingStaysInMonth() {
        for (BusinessDayConvention bdc : BusinessDayConvention.values()) {
            if (bdc == BusinessDayConvention.NONE) continue;
            for (PricingRequest r : SyntheticData.generate(400, 11)) {
                Bond b = r.bond();
                for (CashFlow c : ScheduleGenerator.generate(new Bond(b.id(), b.face(), b.couponRate(), b.frequency(), b.issueDate(),
                        b.maturityDate(), b.dayCount(), bdc, b.redemptionPct()), cal)) {
                    DayOfWeek w = c.paymentDate().getDayOfWeek();
                    isTrue(w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY, bdc + " weekend payment " + c.paymentDate());
                    if (bdc == BusinessDayConvention.MODIFIED_FOLLOWING) {
                        eq(c.accrualEnd().getMonth(), c.paymentDate().getMonth(), "modified following stays in month");
                    }
                }
            }
        }
    }

    @Test
    public void holidaysAreSkipped() {
        // 2030-01-15 is a Tuesday; declare it (and Wednesday) holidays -> FOLLOWING must roll to Thursday
        HolidayCalendar hc = new HolidayCalendar(Set.of(LocalDate.parse("2030-01-15"), LocalDate.parse("2030-01-16")));
        eq(LocalDate.parse("2030-01-17"), BusinessDayConvention.FOLLOWING.adjust(LocalDate.parse("2030-01-15"), hc), "rolled over holidays");
        eq(LocalDate.parse("2030-01-14"), BusinessDayConvention.PRECEDING.adjust(LocalDate.parse("2030-01-15"), hc), "preceding");
    }

    @Test
    public void everySyntheticSchedule_isStrictlyIncreasing_andRepaysPrincipalExactlyOnce() {
        for (PricingRequest r : SyntheticData.generate(2000, 5)) {
            List<CashFlow> cf = ScheduleGenerator.generate(r.bond(), cal);
            BigDecimal principal = BigDecimal.ZERO;
            for (int i = 0; i < cf.size(); i++) {
                if (i > 0) isTrue(cf.get(i).accrualEnd().isAfter(cf.get(i - 1).accrualEnd()), "dates increasing");
                principal = principal.add(cf.get(i).principal());
            }
            close(principal, r.bond().face().toPlainString(), "1e-25", "principal total = face");
            eq(r.bond().maturityDate(), cf.get(cf.size() - 1).accrualEnd(), "last coupon date = maturity");
        }
    }
}
