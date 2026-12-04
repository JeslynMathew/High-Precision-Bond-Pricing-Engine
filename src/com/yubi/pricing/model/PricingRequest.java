package com.yubi.pricing.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/** Either a yield (-> price) or a clean price per 100 (-> yield); exactly one must be supplied. */
public record PricingRequest(Bond bond, LocalDate settlement, BigDecimal yield, BigDecimal cleanPrice) {
    public PricingRequest {
        Objects.requireNonNull(bond, "bond");
        Objects.requireNonNull(settlement, "settlement");
        if ((yield == null) == (cleanPrice == null)) {
            throw new IllegalArgumentException("provide exactly one of yield or cleanPrice");
        }
    }
}
