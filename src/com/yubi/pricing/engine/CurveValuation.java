package com.yubi.pricing.engine;

import java.math.BigDecimal;

public record CurveValuation(BigDecimal cleanPrice, BigDecimal dirtyPrice, BigDecimal accrued) {
}
