package com.yubi.pricing.engine;

import java.math.BigDecimal;

public record YieldResult(BigDecimal yield, int iterations, int bisectionFallbacks) {
}
