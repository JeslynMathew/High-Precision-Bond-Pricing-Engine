package com.yubi.pricing;

import com.yubi.pricing.calendar.BusinessDayConvention;
import com.yubi.pricing.daycount.DayCount;
import com.yubi.pricing.model.Bond;
import java.math.BigDecimal;
import java.time.LocalDate;

final class Fixtures {
    private Fixtures() {}

    static Bond bond(String id, String face, String rate, int freq, String issue, String maturity,
                     DayCount dc, BusinessDayConvention bdc) {
        return new Bond(id, new BigDecimal(face), new BigDecimal(rate), freq, LocalDate.parse(issue),
                LocalDate.parse(maturity), dc, bdc, BigDecimal.valueOf(100));
    }

    static Bond excelBond() {
        return bond("XL", "100", "0.0575", 2, "2007-11-15", "2017-11-15", DayCount.THIRTY_360_US, BusinessDayConvention.NONE);
    }
}
