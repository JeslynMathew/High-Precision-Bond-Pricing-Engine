package com.yubi.pricing.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/** Full-precision result of one pricing request; {@code error != null} means the request failed in isolation. */
public record Quote(String bondId, LocalDate settlement, String mode, BigDecimal yield, BigDecimal cleanPrice,
                    BigDecimal dirtyPrice, BigDecimal accruedInterest, BigDecimal macaulayDuration,
                    BigDecimal modifiedDuration, BigDecimal convexity, BigDecimal dv01,
                    BigDecimal yieldElasticity, BigDecimal settlementAmount, int solverIterations, String error) {

    public static Quote failed(String id, LocalDate settlement, String error) {
        return new Quote(id, settlement, null, null, null, null, null, null, null, null, null, null, null, 0, error);
    }

    /** Presentation form: prices 6dp, yield 10dp, HALF_EVEN. Rounding happens only here, never inside the engine. */
    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("bondId", bondId);
        m.put("settlement", settlement == null ? null : settlement.toString());
        if (error != null) {
            m.put("error", error);
            return m;
        }
        m.put("mode", mode);
        m.put("yield", r(yield, 10));
        m.put("cleanPrice", r(cleanPrice, 6));
        m.put("dirtyPrice", r(dirtyPrice, 6));
        m.put("accruedInterest", r(accruedInterest, 6));
        m.put("macaulayDuration", r(macaulayDuration, 6));
        m.put("modifiedDuration", r(modifiedDuration, 6));
        m.put("convexity", r(convexity, 6));
        m.put("dv01", r(dv01, 6));
        m.put("yieldElasticity", r(yieldElasticity, 6));
        m.put("settlementAmount", r(settlementAmount, 4));
        m.put("solverIterations", solverIterations);
        return m;
    }

    private static BigDecimal r(BigDecimal v, int scale) { return v.setScale(scale, RoundingMode.HALF_EVEN); }
}
