package com.yubi.pricing.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One coupon period. Accrual dates are unadjusted; paymentDate is business-day adjusted. */
public record CashFlow(LocalDate paymentDate, LocalDate accrualStart, LocalDate accrualEnd,
                       LocalDate refStart, LocalDate refEnd, BigDecimal interest, BigDecimal principal) {
    public BigDecimal total() { return interest.add(principal); }
}
