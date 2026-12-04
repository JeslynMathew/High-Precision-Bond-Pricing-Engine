package com.yubi.pricing.engine;

import com.yubi.pricing.model.Bond;
import com.yubi.pricing.model.CashFlow;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Immutable, per-100-face view of the cash flows still owed at a settlement date. Safe to share across threads. */
public final class PreparedBond {
    final Bond bond;
    final LocalDate settlement;
    final List<CashFlow> remaining;
    final BigDecimal[] amounts;   // per 100 face, one per remaining coupon period
    final BigDecimal accrued;     // per 100 face
    final BigDecimal w;           // fraction of the current period still to run (1 - accruedFraction)
    final BigDecimal freq;

    PreparedBond(Bond bond, LocalDate settlement, List<CashFlow> remaining, BigDecimal[] amounts,
                 BigDecimal accrued, BigDecimal w) {
        this.bond = bond;
        this.settlement = settlement;
        this.remaining = remaining;
        this.amounts = amounts;
        this.accrued = accrued;
        this.w = w;
        this.freq = BigDecimal.valueOf(bond.frequency());
    }

    public Bond bond() { return bond; }
    public LocalDate settlement() { return settlement; }
    public List<CashFlow> remainingCashFlows() { return remaining; }
    public BigDecimal accruedPer100() { return accrued; }
}
