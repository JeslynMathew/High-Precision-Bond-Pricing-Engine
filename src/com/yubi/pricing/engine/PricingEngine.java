package com.yubi.pricing.engine;

import com.yubi.pricing.calendar.HolidayCalendar;
import com.yubi.pricing.daycount.DayCount;
import com.yubi.pricing.market.ZeroCurve;
import com.yubi.pricing.math.BigMath;
import com.yubi.pricing.model.Bond;
import com.yubi.pricing.model.CashFlow;
import com.yubi.pricing.model.PricingRequest;
import com.yubi.pricing.model.Quote;
import com.yubi.pricing.schedule.ScheduleGenerator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Stateless (hence thread-safe) bond pricing engine.
 *
 * <p>Street-convention formulation, per 100 face, with f coupons/year, x = 1 + y/f, and the current period
 * accrued fraction a = DCF(periodStart, settle) / DCF(periodStart, periodEnd), w = 1 - a:
 * <pre>
 *   Dirty(y) = sum_j CF_j * x^-(w + j)          Clean = Dirty - Accrued,  Accrued = a * Coupon_current
 *   dP/dy    = -sum_j PV_j t_j / (f x)           MacD = sum_j PV_j (t_j / f) / Dirty,   ModD = MacD / x
 *   d2P/dy2  =  sum_j PV_j t_j (t_j + 1) / (f x)^2,   Convexity = d2P/dy2 / Dirty
 * </pre>
 * with t_j = w + j. Discount factors are produced with one exp() and then repeated multiplication by 1/x.
 */
public final class PricingEngine {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal BP = new BigDecimal("0.0001");
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal LOWER_YIELD = new BigDecimal("-0.99");
    private static final BigDecimal MAX_YIELD = BigDecimal.valueOf(1000);
    private static final BigDecimal PRICE_TOL = new BigDecimal("1e-20");
    private static final BigDecimal STEP_TOL = new BigDecimal("1e-30");
    private static final int MAX_ITER = 300;

    private final HolidayCalendar calendar;

    public PricingEngine() { this(HolidayCalendar.WEEKENDS_ONLY); }

    public PricingEngine(HolidayCalendar calendar) { this.calendar = Objects.requireNonNull(calendar); }

    public List<CashFlow> schedule(Bond b) { return ScheduleGenerator.generate(b, calendar); }

    public PreparedBond prepare(Bond b, LocalDate settle) {
        Objects.requireNonNull(settle, "settlement");
        if (settle.isBefore(b.issueDate())) throw new IllegalArgumentException("settlement is before issue date");
        if (!settle.isBefore(b.maturityDate())) throw new IllegalArgumentException("settlement is on/after maturity");

        List<CashFlow> all = schedule(b);
        int idx = 0;
        while (!all.get(idx).accrualEnd().isAfter(settle)) idx++;
        List<CashFlow> remaining = all.subList(idx, all.size());
        CashFlow cur = remaining.get(0);

        DayCount dc = b.dayCount();
        BigDecimal num = dc.fraction(cur.accrualStart(), settle, cur.refStart(), cur.refEnd(), b.frequency());
        BigDecimal den = dc.fraction(cur.accrualStart(), cur.accrualEnd(), cur.refStart(), cur.refEnd(), b.frequency());
        BigDecimal a = num.divide(den, BigMath.MC);

        BigDecimal scale = HUNDRED.divide(b.face(), BigMath.MC);
        BigDecimal[] amounts = new BigDecimal[remaining.size()];
        for (int i = 0; i < amounts.length; i++) amounts[i] = remaining.get(i).total().multiply(scale, BigMath.MC);
        BigDecimal accrued = cur.interest().multiply(a, BigMath.MC).multiply(scale, BigMath.MC);
        return new PreparedBond(b, settle, remaining, amounts, accrued, BigDecimal.ONE.subtract(a));
    }

    private record Eval(BigDecimal dirty, BigDecimal dP, BigDecimal d2P, BigDecimal sumTPV, BigDecimal x) {}

    private Eval eval(PreparedBond pb, BigDecimal y) {
        BigDecimal x = BigDecimal.ONE.add(y.divide(pb.freq, BigMath.MC), BigMath.MC);
        if (x.signum() <= 0) throw new ArithmeticException("yield must exceed -100% * frequency");
        BigDecimal v = BigDecimal.ONE.divide(x, BigMath.MC);
        BigDecimal df = pb.w.signum() == 0
                ? BigDecimal.ONE
                : BigMath.exp(pb.w.multiply(BigMath.ln(x), BigMath.MC).negate());
        BigDecimal sPV = BigDecimal.ZERO;
        BigDecimal sTPV = BigDecimal.ZERO;
        BigDecimal sT2 = BigDecimal.ZERO;
        BigDecimal t = pb.w;
        for (BigDecimal cf : pb.amounts) {
            BigDecimal pv = cf.multiply(df, BigMath.MC);
            BigDecimal tpv = pv.multiply(t, BigMath.MC);
            sPV = sPV.add(pv, BigMath.MC);
            sTPV = sTPV.add(tpv, BigMath.MC);
            sT2 = sT2.add(tpv.multiply(t.add(BigDecimal.ONE), BigMath.MC), BigMath.MC);
            df = df.multiply(v, BigMath.MC);
            t = t.add(BigDecimal.ONE);
        }
        BigDecimal fx = pb.freq.multiply(x, BigMath.MC);
        BigDecimal dP = sTPV.divide(fx, BigMath.MC).negate();
        BigDecimal d2P = sT2.divide(fx.multiply(fx, BigMath.MC), BigMath.MC);
        return new Eval(sPV, dP, d2P, sTPV, x);
    }

    public PriceResult priceAtYield(PreparedBond pb, BigDecimal y) {
        Eval e = eval(pb, y);
        BigDecimal mac = e.sumTPV.divide(pb.freq.multiply(e.dirty, BigMath.MC), BigMath.MC);
        BigDecimal mod = mac.divide(e.x, BigMath.MC);
        BigDecimal convexity = e.d2P.divide(e.dirty, BigMath.MC);
        BigDecimal dv01 = e.dP.negate().multiply(BP, BigMath.MC);
        return new PriceResult(y, e.dirty.subtract(pb.accrued), e.dirty, pb.accrued, mac, mod, convexity, dv01);
    }

    /** Safeguarded Newton-Raphson (analytic derivative) inside a maintained bracket; bisects when Newton leaves it. */
    public YieldResult yieldFromCleanPrice(PreparedBond pb, BigDecimal cleanPrice) {
        if (cleanPrice.signum() <= 0) throw new IllegalArgumentException("clean price must be positive");
        BigDecimal target = cleanPrice.add(pb.accrued);

        BigDecimal lo = LOWER_YIELD;
        BigDecimal hi = BigDecimal.ONE;
        if (eval(pb, lo).dirty.compareTo(target) < 0) {
            throw new ArithmeticException("price too high: implied yield below -99%");
        }
        while (eval(pb, hi).dirty.compareTo(target) > 0) {
            hi = hi.multiply(TWO);
            if (hi.compareTo(MAX_YIELD) > 0) throw new ArithmeticException("price too low: implied yield above 100000%");
        }

        BigDecimal y = pb.bond.couponRate().max(lo).min(hi);
        int bisections = 0;
        for (int iter = 1; iter <= MAX_ITER; iter++) {
            Eval e = eval(pb, y);
            BigDecimal fv = e.dirty.subtract(target);
            if (fv.abs().compareTo(PRICE_TOL) <= 0) return new YieldResult(y, iter, bisections);
            if (fv.signum() > 0) lo = y; else hi = y;   // price decreases in yield
            BigDecimal next = y.subtract(fv.divide(e.dP, BigMath.MC), BigMath.MC);
            if (next.compareTo(lo) <= 0 || next.compareTo(hi) >= 0) {
                next = lo.add(hi).divide(TWO, BigMath.MC);
                bisections++;
            }
            boolean converged = next.subtract(y).abs().compareTo(STEP_TOL) <= 0;
            y = next;
            if (converged) return new YieldResult(y, iter, bisections);
        }
        throw new ArithmeticException("yield solver did not converge");
    }

    /** Discounts at continuously compounded zero rates (+ spread), time measured ACT/365F from settlement. */
    public CurveValuation priceFromCurve(PreparedBond pb, ZeroCurve curve, BigDecimal spread) {
        BigDecimal scale = HUNDRED.divide(pb.bond.face(), BigMath.MC);
        BigDecimal dirty = BigDecimal.ZERO;
        for (CashFlow cf : pb.remaining) {
            LocalDate pay = cf.paymentDate().isBefore(pb.settlement) ? pb.settlement : cf.paymentDate();
            BigDecimal t = DayCount.ACT_365F.fraction(pb.settlement, pay);
            BigDecimal rate = curve.rate(t).add(spread, BigMath.MC);
            BigDecimal df = BigMath.exp(rate.multiply(t, BigMath.MC).negate());
            dirty = dirty.add(cf.total().multiply(scale, BigMath.MC).multiply(df, BigMath.MC), BigMath.MC);
        }
        return new CurveValuation(dirty.subtract(pb.accrued), dirty, pb.accrued);
    }

    /** Never throws for bad input: failures are returned inside the Quote so one bad row cannot poison a batch. */
    public Quote quote(PricingRequest r) {
        try {
            PreparedBond pb = prepare(r.bond(), r.settlement());
            BigDecimal y;
            int iterations = 0;
            String mode;
            if (r.yield() != null) {
                y = r.yield();
                mode = "PRICE_FROM_YIELD";
            } else {
                YieldResult yr = yieldFromCleanPrice(pb, r.cleanPrice());
                y = yr.yield();
                iterations = yr.iterations();
                mode = "YIELD_FROM_PRICE";
            }
            PriceResult p = priceAtYield(pb, y);
            BigDecimal elasticity = p.modifiedDuration().negate().multiply(y, BigMath.MC);
            BigDecimal amount = p.dirtyPrice().multiply(r.bond().face(), BigMath.MC).divide(HUNDRED, BigMath.MC);
            return new Quote(r.bond().id(), r.settlement(), mode, y, p.cleanPrice(), p.dirtyPrice(), p.accrued(),
                    p.macaulayDuration(), p.modifiedDuration(), p.convexity(), p.dv01(), elasticity, amount,
                    iterations, null);
        } catch (RuntimeException ex) {
            return Quote.failed(r.bond().id(), r.settlement(), ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }
}
