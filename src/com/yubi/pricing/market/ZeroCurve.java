package com.yubi.pricing.market;

import com.yubi.pricing.math.BigMath;
import java.math.BigDecimal;
import java.util.List;

/** Immutable zero curve (continuously compounded), linear interpolation, flat extrapolation. */
public final class ZeroCurve {
    private final BigDecimal[] tenors;
    private final BigDecimal[] rates;

    public ZeroCurve(List<BigDecimal> tenors, List<BigDecimal> rates) {
        if (tenors.isEmpty() || tenors.size() != rates.size()) {
            throw new IllegalArgumentException("curve needs matching, non-empty tenor/rate lists");
        }
        for (int i = 0; i < tenors.size(); i++) {
            if (tenors.get(i).signum() <= 0) throw new IllegalArgumentException("tenors must be positive");
            if (i > 0 && tenors.get(i).compareTo(tenors.get(i - 1)) <= 0) {
                throw new IllegalArgumentException("tenors must be strictly increasing");
            }
        }
        this.tenors = tenors.toArray(new BigDecimal[0]);
        this.rates = rates.toArray(new BigDecimal[0]);
    }

    public BigDecimal rate(BigDecimal t) {
        int n = tenors.length;
        if (t.compareTo(tenors[0]) <= 0) return rates[0];
        if (t.compareTo(tenors[n - 1]) >= 0) return rates[n - 1];
        int i = 1;
        while (t.compareTo(tenors[i]) > 0) i++;
        BigDecimal w = t.subtract(tenors[i - 1]).divide(tenors[i].subtract(tenors[i - 1]), BigMath.MC);
        return rates[i - 1].add(w.multiply(rates[i].subtract(rates[i - 1]), BigMath.MC), BigMath.MC);
    }
}
