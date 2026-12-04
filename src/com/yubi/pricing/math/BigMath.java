package com.yubi.pricing.math;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** Arbitrary-precision ln/exp so that discount factors never touch binary floating point. */
public final class BigMath {
    private BigMath() {}

    /** Internal working precision (50 significant digits); outputs are rounded by callers. */
    public static final MathContext MC = new MathContext(50, RoundingMode.HALF_EVEN);
    private static final BigDecimal EPS = new BigDecimal("1e-58");
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal QUARTER = new BigDecimal("0.25");
    private static final BigDecimal LN_LO = new BigDecimal("0.9");
    private static final BigDecimal LN_HI = new BigDecimal("1.1");
    private static final BigDecimal EXP_LIMIT = BigDecimal.valueOf(100_000);

    /** Natural log: square-root range reduction into [0.9, 1.1], then ln r = 2*atanh((r-1)/(r+1)). */
    public static BigDecimal ln(BigDecimal x) {
        if (x.signum() <= 0) throw new ArithmeticException("ln of non-positive number");
        int k = 0;
        BigDecimal r = x;
        while (r.compareTo(LN_LO) < 0 || r.compareTo(LN_HI) > 0) {
            r = r.sqrt(MC);
            k++;
        }
        BigDecimal z = r.subtract(BigDecimal.ONE).divide(r.add(BigDecimal.ONE), MC);
        BigDecimal z2 = z.multiply(z, MC);
        BigDecimal term = z;
        BigDecimal sum = BigDecimal.ZERO;
        for (int n = 1; n < 600; n += 2) {
            BigDecimal t = term.divide(BigDecimal.valueOf(n), MC);
            sum = sum.add(t, MC);
            if (t.abs().compareTo(EPS) < 0) break;
            term = term.multiply(z2, MC);
        }
        return sum.multiply(TWO.pow(k + 1), MC);
    }

    /** exp(x): halve until |x| <= 1/4, Taylor series, then square back. */
    public static BigDecimal exp(BigDecimal x) {
        if (x.abs().compareTo(EXP_LIMIT) > 0) throw new ArithmeticException("exp argument out of range");
        int k = 0;
        BigDecimal r = x;
        while (r.abs().compareTo(QUARTER) > 0) {
            r = r.divide(TWO, MC);
            k++;
        }
        BigDecimal term = BigDecimal.ONE;
        BigDecimal sum = BigDecimal.ONE;
        for (int n = 1; n < 300; n++) {
            term = term.multiply(r, MC).divide(BigDecimal.valueOf(n), MC);
            sum = sum.add(term, MC);
            if (term.abs().compareTo(EPS) < 0) break;
        }
        for (int i = 0; i < k; i++) sum = sum.multiply(sum, MC);
        return sum;
    }
}
