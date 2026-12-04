package com.yubi.pricing.engine;

import java.math.BigDecimal;

/** Price (per 100 face) and analytic risk at a given yield. */
public record PriceResult(BigDecimal yield, BigDecimal cleanPrice, BigDecimal dirtyPrice, BigDecimal accrued,
                          BigDecimal macaulayDuration, BigDecimal modifiedDuration, BigDecimal convexity,
                          BigDecimal dv01) {
}
