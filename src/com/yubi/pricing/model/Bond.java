package com.yubi.pricing.model;

import com.yubi.pricing.calendar.BusinessDayConvention;
import com.yubi.pricing.daycount.DayCount;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/** Term sheet of a fixed-rate (or zero-coupon, rate = 0) bullet bond. Validated on construction. */
public record Bond(String id, BigDecimal face, BigDecimal couponRate, int frequency, LocalDate issueDate,
                   LocalDate maturityDate, DayCount dayCount, BusinessDayConvention bdc, BigDecimal redemptionPct) {

    public Bond {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(face, "face");
        Objects.requireNonNull(couponRate, "couponRate");
        Objects.requireNonNull(issueDate, "issueDate");
        Objects.requireNonNull(maturityDate, "maturityDate");
        Objects.requireNonNull(dayCount, "dayCount");
        Objects.requireNonNull(bdc, "bdc");
        Objects.requireNonNull(redemptionPct, "redemptionPct");
        if (face.signum() <= 0) throw new IllegalArgumentException("face must be positive");
        if (couponRate.signum() < 0 || couponRate.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("couponRate must be within [0, 1]");
        }
        if (frequency != 1 && frequency != 2 && frequency != 4 && frequency != 12) {
            throw new IllegalArgumentException("frequency must be 1, 2, 4 or 12");
        }
        if (!maturityDate.isAfter(issueDate)) throw new IllegalArgumentException("maturity must be after issue");
        if (redemptionPct.signum() <= 0) throw new IllegalArgumentException("redemptionPct must be positive");
    }
}
