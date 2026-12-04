package com.yubi.pricing;

import static com.yubi.testkit.Assert.close;
import static com.yubi.testkit.Assert.closeTo;
import static com.yubi.testkit.Assert.eq;
import static com.yubi.testkit.Assert.isTrue;
import static com.yubi.testkit.Assert.throwsOf;

import com.yubi.pricing.calendar.BusinessDayConvention;
import com.yubi.pricing.daycount.DayCount;
import com.yubi.pricing.engine.PreparedBond;
import com.yubi.pricing.engine.PriceResult;
import com.yubi.pricing.engine.PricingEngine;
import com.yubi.pricing.engine.YieldResult;
import com.yubi.pricing.market.ZeroCurve;
import com.yubi.pricing.math.BigMath;
import com.yubi.pricing.model.Bond;
import com.yubi.pricing.model.PricingRequest;
import com.yubi.pricing.model.Quote;
import com.yubi.testkit.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public class PricingTest {
    private final PricingEngine engine = new PricingEngine();
    private static BigDecimal bd(String s) { return new BigDecimal(s); }
    private static LocalDate d(String s) { return LocalDate.parse(s); }

    @Test
    public void bigMath_matchesKnownConstants() {
        close(BigMath.exp(BigDecimal.ONE), "2.7182818284590452353602874713526624977572470937", "1e-45", "e");
        close(BigMath.ln(bd("2")), "0.6931471805599453094172321214581765680755001344", "1e-45", "ln 2");
        close(BigMath.ln(BigMath.exp(bd("3.7"))), "3.7", "1e-40", "ln(exp(x)) = x");
        close(BigMath.exp(bd("-0.0123")).multiply(BigMath.exp(bd("0.0123")), BigMath.MC), "1", "1e-45", "exp(-x)exp(x)=1");
        throwsOf(ArithmeticException.class, () -> BigMath.ln(BigDecimal.ZERO), "ln(0)");
    }

    @Test
    public void excelParity_PRICE_function() {
        // Excel docs: PRICE(2008-02-15, 2017-11-15, 5.75%, 6.5%, 100, 2, 0) = 94.63436162
        Bond b = Fixtures.excelBond();
        PreparedBond pb = engine.prepare(b, d("2008-02-15"));
        PriceResult r = engine.priceAtYield(pb, bd("0.065"));
        close(r.cleanPrice(), "94.63436162", "5e-9", "clean price parity with Excel");
        close(r.accrued(), "1.4375", "1e-30", "accrued = 5.75/2 * 0.5");
        closeTo(r.dirtyPrice(), r.cleanPrice().add(r.accrued()), "1e-40", "dirty = clean + accrued");
    }

    @Test
    public void textbookValue_tenYearFivePercentAtSixPercent() {
        Bond b = Fixtures.bond("T", "100", "0.05", 2, "2020-01-15", "2030-01-15", DayCount.THIRTY_360_US, BusinessDayConvention.NONE);
        PriceResult r = engine.priceAtYield(engine.prepare(b, d("2020-01-15")), bd("0.06"));
        close(r.cleanPrice(), "92.5613", "5e-5", "10y 5% semi @ 6%");
        close(r.accrued(), "0", "0", "no accrual on a coupon date");
    }

    @Test
    public void parBond_priceEqualsFaceWhenYieldEqualsCoupon() {
        for (int f : new int[] {1, 2, 4, 12}) {
            Bond b = Fixtures.bond("P", "100", "0.0725", f, "2021-06-30", "2031-06-30", DayCount.THIRTY_360_US, BusinessDayConvention.NONE);
            PriceResult r = engine.priceAtYield(engine.prepare(b, d("2021-06-30")), bd("0.0725"));
            close(r.cleanPrice(), "100", "1e-30", "par for frequency " + f);
        }
    }

    @Test
    public void parBond_holdsEvenForMonthEndMonthlySchedulesWhere30_360HasA28DayFebruary() {
        // Regression: Feb period is 28 days under 30/360 US, but the regular coupon must still be face*rate/12.
        Bond b = Fixtures.bond("EOM", "100", "0.0725", 12, "2021-06-30", "2031-06-30", DayCount.THIRTY_360_US, BusinessDayConvention.NONE);
        PriceResult r = engine.priceAtYield(engine.prepare(b, d("2021-06-30")), bd("0.0725"));
        close(r.cleanPrice(), "100", "1e-30", "par on month-end monthly bond");
    }

    @Test
    public void zeroCoupon_closedForm() {
        Bond b = Fixtures.bond("Z", "100", "0", 2, "2024-04-01", "2029-04-01", DayCount.THIRTY_360_US, BusinessDayConvention.NONE);
        PriceResult r = engine.priceAtYield(engine.prepare(b, d("2024-04-01")), bd("0.08"));
        BigDecimal expected = bd("100").divide(bd("1.04").pow(10), BigMath.MC);
        closeTo(r.cleanPrice(), expected, "1e-35", "100 / (1+y/2)^10");
        close(r.macaulayDuration(), "5", "1e-35", "zero-coupon Macaulay duration = maturity");
    }

    @Test
    public void analyticRisk_matchesFiniteDifferences() {
        Bond b = Fixtures.bond("R", "100", "0.065", 2, "2019-03-15", "2034-03-15", DayCount.ACT_ACT_ICMA, BusinessDayConvention.FOLLOWING);
        PreparedBond pb = engine.prepare(b, d("2024-05-02"));
        BigDecimal y = bd("0.071");
        BigDecimal h = bd("0.000001");
        PriceResult mid = engine.priceAtYield(pb, y);
        PriceResult up = engine.priceAtYield(pb, y.add(h));
        PriceResult dn = engine.priceAtYield(pb, y.subtract(h));
        BigDecimal dP = up.dirtyPrice().subtract(dn.dirtyPrice()).divide(h.multiply(bd("2")), BigMath.MC);
        BigDecimal d2P = up.dirtyPrice().subtract(mid.dirtyPrice().multiply(bd("2"))).add(dn.dirtyPrice()).divide(h.multiply(h), BigMath.MC);
        closeTo(mid.modifiedDuration().multiply(mid.dirtyPrice()).negate(), dP, "1e-7", "dP/dy from ModD");
        closeTo(mid.convexity().multiply(mid.dirtyPrice()), d2P, "1e-3", "d2P/dy2 from convexity");
        closeTo(mid.dv01(), dP.negate().multiply(bd("0.0001")), "1e-10", "DV01");
    }

    @Test
    public void yieldSolver_roundTrips_andReportsConvergence() {
        Bond b = Fixtures.excelBond();
        PreparedBond pb = engine.prepare(b, d("2008-02-15"));
        for (String y : new String[] {"0.0001", "0.02", "0.065", "0.25", "0.9"}) {
            PriceResult p = engine.priceAtYield(pb, bd(y));
            YieldResult s = engine.yieldFromCleanPrice(pb, p.cleanPrice());
            close(s.yield(), y, "1e-18", "round trip at y=" + y);
            isTrue(s.iterations() < 40, "converges quickly: " + s.iterations());
        }
    }

    @Test
    public void yieldSolver_handlesExtremePricesAndNegativeYields() {
        Bond b = Fixtures.bond("X", "100", "0.05", 2, "2024-01-15", "2034-01-15", DayCount.THIRTY_360_US, BusinessDayConvention.NONE);
        PreparedBond pb = engine.prepare(b, d("2024-01-15"));
        BigDecimal cheap = engine.yieldFromCleanPrice(pb, bd("5")).yield();
        isTrue(cheap.compareTo(bd("0.5")) > 0, "distressed price -> very high yield: " + cheap);
        // total undiscounted cash flow is 150, so any price above 150 implies a negative yield
        BigDecimal rich = engine.yieldFromCleanPrice(pb, bd("160")).yield();
        isTrue(rich.signum() < 0, "price above total cash flows -> negative yield: " + rich);
        throwsOf(ArithmeticException.class, () -> engine.yieldFromCleanPrice(pb, bd("1e30")), "price above what a -99% yield can produce");
        throwsOf(ArithmeticException.class, () -> engine.yieldFromCleanPrice(pb, bd("1e-60")), "price below what a 100000% yield can produce");
        throwsOf(IllegalArgumentException.class, () -> engine.yieldFromCleanPrice(pb, bd("-1")), "negative price");
    }

    @Test
    public void settlementEdgeCases() {
        Bond b = Fixtures.bond("E", "100", "0.06", 2, "2024-01-15", "2029-01-15", DayCount.THIRTY_360_US, BusinessDayConvention.NONE);
        throwsOf(IllegalArgumentException.class, () -> engine.prepare(b, d("2029-01-15")), "settle on maturity");
        throwsOf(IllegalArgumentException.class, () -> engine.prepare(b, d("2023-12-31")), "settle before issue");
        // day before maturity: only the last coupon + principal remain, accrual almost a full period
        PreparedBond pb = engine.prepare(b, d("2029-01-14"));
        eq(1, pb.remainingCashFlows().size(), "single remaining cash flow");
        // 103 discounted for w = 1/180 of a period at x = 1.03:  103 * exp(-ln(1.03)/180)
        BigDecimal expected = bd("103").multiply(BigMath.exp(BigMath.ln(bd("1.03")).divide(bd("180"), BigMath.MC).negate()), BigMath.MC);
        closeTo(engine.priceAtYield(pb, bd("0.06")).dirtyPrice(), expected, "1e-30", "one day to maturity");
        // on a coupon date accrued interest is exactly zero and the *next* period is current
        PreparedBond onCoupon = engine.prepare(b, d("2026-07-15"));
        close(onCoupon.accruedPer100(), "0", "0", "accrued at coupon date");
    }

    @Test
    public void invalidTermSheetsAreRejected() {
        throwsOf(IllegalArgumentException.class, () -> Fixtures.bond("x", "0", "0.05", 2, "2020-01-01", "2030-01-01", DayCount.ACT_360, BusinessDayConvention.NONE), "zero face");
        throwsOf(IllegalArgumentException.class, () -> Fixtures.bond("x", "100", "1.5", 2, "2020-01-01", "2030-01-01", DayCount.ACT_360, BusinessDayConvention.NONE), "coupon > 100%");
        throwsOf(IllegalArgumentException.class, () -> Fixtures.bond("x", "100", "0.05", 3, "2020-01-01", "2030-01-01", DayCount.ACT_360, BusinessDayConvention.NONE), "frequency 3");
        throwsOf(IllegalArgumentException.class, () -> Fixtures.bond("x", "100", "0.05", 2, "2030-01-01", "2020-01-01", DayCount.ACT_360, BusinessDayConvention.NONE), "maturity before issue");
        throwsOf(IllegalArgumentException.class, () -> new PricingRequest(Fixtures.excelBond(), d("2008-02-15"), null, null), "no yield or price");
        throwsOf(IllegalArgumentException.class, () -> new PricingRequest(Fixtures.excelBond(), d("2008-02-15"), bd("0.05"), bd("99")), "both yield and price");
    }

    @Test
    public void quoteNeverThrows_andReportsErrorInline() {
        Bond b = Fixtures.excelBond();
        Quote q = engine.quote(new PricingRequest(b, d("2030-01-01"), bd("0.05"), null));
        isTrue(q.error() != null && q.error().contains("maturity"), "error reported inline: " + q.error());
        Quote q2 = engine.quote(new PricingRequest(b, d("2008-02-15"), bd("-2.5"), null));
        isTrue(q2.error() != null, "yield below -100%*f rejected: " + q2.error());
    }

    @Test
    public void quoteIsDeterministic() {
        PricingRequest r = new PricingRequest(Fixtures.excelBond(), d("2008-02-15"), bd("0.065"), null);
        eq(engine.quote(r), engine.quote(r), "same input -> identical full-precision output");
    }

    @Test
    public void curvePricing_flatCurveMatchesClosedForm() {
        Bond b = Fixtures.bond("C", "100", "0.06", 2, "2024-01-15", "2027-01-15", DayCount.ACT_365F, BusinessDayConvention.NONE);
        PreparedBond pb = engine.prepare(b, d("2024-01-15"));
        ZeroCurve flat = new ZeroCurve(List.of(bd("1"), bd("10")), List.of(bd("0.05"), bd("0.05")));
        var v = engine.priceFromCurve(pb, flat, BigDecimal.ZERO);
        BigDecimal manual = BigDecimal.ZERO;
        for (var cf : pb.remainingCashFlows()) {
            BigDecimal t = DayCount.ACT_365F.fraction(d("2024-01-15"), cf.paymentDate());
            manual = manual.add(cf.total().multiply(BigMath.exp(t.multiply(bd("0.05")).negate()), BigMath.MC), BigMath.MC);
        }
        closeTo(v.dirtyPrice(), manual, "1e-30", "curve price = sum CF * exp(-r t)");
        var wide = engine.priceFromCurve(pb, flat, bd("0.01"));
        isTrue(wide.dirtyPrice().compareTo(v.dirtyPrice()) < 0, "positive spread lowers price");
    }

    @Test
    public void zeroCurve_interpolation() {
        ZeroCurve c = new ZeroCurve(List.of(bd("1"), bd("3")), List.of(bd("0.04"), bd("0.06")));
        close(c.rate(bd("2")), "0.05", "1e-40", "linear midpoint");
        close(c.rate(bd("0.1")), "0.04", "0", "flat left extrapolation");
        close(c.rate(bd("30")), "0.06", "0", "flat right extrapolation");
        throwsOf(IllegalArgumentException.class, () -> new ZeroCurve(List.of(bd("2"), bd("1")), List.of(bd("0.1"), bd("0.1"))), "non-increasing tenors");
    }
}
