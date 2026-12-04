package com.yubi.pricing;

import static com.yubi.testkit.Assert.closeTo;
import static com.yubi.testkit.Assert.isTrue;

import com.yubi.pricing.data.SyntheticData;
import com.yubi.pricing.engine.PreparedBond;
import com.yubi.pricing.engine.PriceResult;
import com.yubi.pricing.engine.PricingEngine;
import com.yubi.pricing.engine.YieldResult;
import com.yubi.pricing.math.BigMath;
import com.yubi.pricing.model.PricingRequest;
import com.yubi.testkit.Test;
import java.math.BigDecimal;
import java.util.List;

/** Seeded randomized invariants over ~1,500 bonds spanning every convention, stub, frequency and month-end. */
public class PropertyTest {
    private static final BigDecimal BUMP = new BigDecimal("0.0025");
    private static final BigDecimal ONE_BP = new BigDecimal("0.0001");
    private final PricingEngine engine = new PricingEngine();
    private final List<PricingRequest> universe = SyntheticData.generate(1500, 2024);

    @Test
    public void everyGeneratedRequestPrices() {
        for (PricingRequest r : universe) {
            isTrue(engine.quote(r).error() == null, "unexpected failure for " + r.bond().id() + ": " + engine.quote(r).error());
        }
    }

    @Test
    public void priceIsStrictlyDecreasingInYield() {
        for (PricingRequest r : universe) {
            PreparedBond pb = engine.prepare(r.bond(), r.settlement());
            BigDecimal p0 = engine.priceAtYield(pb, r.yield()).dirtyPrice();
            BigDecimal p1 = engine.priceAtYield(pb, r.yield().add(BUMP)).dirtyPrice();
            isTrue(p1.compareTo(p0) < 0, "monotonicity violated for " + r.bond().id());
        }
    }

    @Test
    public void yieldPriceRoundTrip_isWithin1e15() {
        for (PricingRequest r : universe) {
            PreparedBond pb = engine.prepare(r.bond(), r.settlement());
            PriceResult p = engine.priceAtYield(pb, r.yield());
            YieldResult s = engine.yieldFromCleanPrice(pb, p.cleanPrice());
            closeTo(s.yield(), r.yield(), "1e-15", "round trip " + r.bond().id());
        }
    }

    @Test
    public void accountingIdentities() {
        for (PricingRequest r : universe) {
            PreparedBond pb = engine.prepare(r.bond(), r.settlement());
            PriceResult p = engine.priceAtYield(pb, r.yield());
            closeTo(p.dirtyPrice(), p.cleanPrice().add(p.accrued()), "1e-40", "dirty = clean + accrued " + r.bond().id());
            isTrue(p.accrued().signum() >= 0, "accrued >= 0 for " + r.bond().id());
            // accrued can never exceed one period's coupon (<= rate * 100 * 1.02 for annual ACT/360 worst case)
            BigDecimal ceiling = r.bond().couponRate().multiply(BigDecimal.valueOf(102));
            isTrue(p.accrued().compareTo(ceiling) <= 0, "accrued within one coupon for " + r.bond().id());
        }
    }

    @Test
    public void riskMeasuresAreSane() {
        for (PricingRequest r : universe) {
            PreparedBond pb = engine.prepare(r.bond(), r.settlement());
            PriceResult p = engine.priceAtYield(pb, r.yield());
            isTrue(p.macaulayDuration().signum() > 0, "MacD > 0 " + r.bond().id());
            isTrue(p.modifiedDuration().compareTo(p.macaulayDuration()) < 0, "ModD < MacD for y>0 " + r.bond().id());
            isTrue(p.convexity().signum() > 0, "convexity > 0 " + r.bond().id());
        }
    }

    @Test
    public void dv01_matchesCentralDifference() {
        for (PricingRequest r : universe.subList(0, 300)) {
            PreparedBond pb = engine.prepare(r.bond(), r.settlement());
            PriceResult p = engine.priceAtYield(pb, r.yield());
            BigDecimal up = engine.priceAtYield(pb, r.yield().add(ONE_BP)).dirtyPrice();
            BigDecimal dn = engine.priceAtYield(pb, r.yield().subtract(ONE_BP)).dirtyPrice();
            BigDecimal numeric = dn.subtract(up).divide(new BigDecimal("2"));
            BigDecimal relErr = p.dv01().subtract(numeric).abs().divide(p.dv01(), java.math.MathContext.DECIMAL64);
            isTrue(relErr.compareTo(new BigDecimal("1e-4")) < 0, "DV01 vs bump for " + r.bond().id() + " relErr=" + relErr);
        }
    }

    @Test
    public void zeroCoupon_macaulayDurationIsTheSingleCashFlowTime() {
        // One cash flow at t periods => dirty = 100 * x^-t  =>  t = -ln(dirty/100) / ln(x), and MacD = t / f.
        int checked = 0;
        for (PricingRequest r : universe) {
            if (r.bond().couponRate().signum() != 0) continue;
            PreparedBond pb = engine.prepare(r.bond(), r.settlement());
            PriceResult p = engine.priceAtYield(pb, r.yield());
            BigDecimal f = BigDecimal.valueOf(r.bond().frequency());
            BigDecimal x = BigDecimal.ONE.add(r.yield().divide(f, BigMath.MC), BigMath.MC);
            BigDecimal t = BigMath.ln(p.dirtyPrice().divide(BigDecimal.valueOf(100), BigMath.MC)).negate()
                    .divide(BigMath.ln(x), BigMath.MC);
            closeTo(p.macaulayDuration(), t.divide(f, BigMath.MC), "1e-30", "zero-coupon MacD " + r.bond().id());
            checked++;
        }
        isTrue(checked > 50, "generator produced enough zero-coupon bonds: " + checked);
    }
}
