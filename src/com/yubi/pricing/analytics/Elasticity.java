package com.yubi.pricing.analytics;

import com.yubi.pricing.math.BigMath;
import java.math.BigDecimal;
import java.util.List;

/**
 * "Price elasticity of demand" is ambiguous in the brief, so two explicit readings are supported:
 * (1) rate elasticity of price  eps_y = (dP/dy)(y/P) = -ModD * y  (computed in the engine / Quote), and
 * (2) demand elasticity from order data: slope of OLS fit ln Q = a + b ln P  (constant-elasticity model).
 */
public final class Elasticity {
    private Elasticity() {}

    public record Observation(BigDecimal price, BigDecimal quantity) {}

    public record DemandElasticity(BigDecimal elasticity, BigDecimal rSquared, int observations) {}

    public static DemandElasticity estimateDemand(List<Observation> obs) {
        int n = obs.size();
        if (n < 3) throw new IllegalArgumentException("need at least 3 observations");
        BigDecimal[] x = new BigDecimal[n];
        BigDecimal[] y = new BigDecimal[n];
        for (int i = 0; i < n; i++) {
            Observation o = obs.get(i);
            if (o.price().signum() <= 0 || o.quantity().signum() <= 0) {
                throw new IllegalArgumentException("price and quantity must be positive");
            }
            x[i] = BigMath.ln(o.price());
            y[i] = BigMath.ln(o.quantity());
        }
        BigDecimal nn = BigDecimal.valueOf(n);
        BigDecimal mx = sum(x).divide(nn, BigMath.MC);
        BigDecimal my = sum(y).divide(nn, BigMath.MC);
        BigDecimal sxx = BigDecimal.ZERO;
        BigDecimal sxy = BigDecimal.ZERO;
        BigDecimal syy = BigDecimal.ZERO;
        for (int i = 0; i < n; i++) {
            BigDecimal dx = x[i].subtract(mx);
            BigDecimal dy = y[i].subtract(my);
            sxx = sxx.add(dx.multiply(dx, BigMath.MC), BigMath.MC);
            sxy = sxy.add(dx.multiply(dy, BigMath.MC), BigMath.MC);
            syy = syy.add(dy.multiply(dy, BigMath.MC), BigMath.MC);
        }
        if (sxx.compareTo(new BigDecimal("1e-30")) < 0) {
            throw new IllegalArgumentException("prices have no variation; elasticity is not identified");
        }
        BigDecimal beta = sxy.divide(sxx, BigMath.MC);
        BigDecimal r2 = syy.compareTo(new BigDecimal("1e-30")) < 0
                ? BigDecimal.ZERO
                : sxy.multiply(sxy, BigMath.MC).divide(sxx.multiply(syy, BigMath.MC), BigMath.MC);
        return new DemandElasticity(beta, r2, n);
    }

    private static BigDecimal sum(BigDecimal[] v) {
        BigDecimal s = BigDecimal.ZERO;
        for (BigDecimal d : v) s = s.add(d, BigMath.MC);
        return s;
    }
}
