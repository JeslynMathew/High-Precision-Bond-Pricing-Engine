package com.yubi.pricing.api;

import com.yubi.pricing.calendar.BusinessDayConvention;
import com.yubi.pricing.daycount.DayCount;
import com.yubi.pricing.model.Bond;
import com.yubi.pricing.model.PricingRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

/** Maps parsed JSON into validated domain objects. Any malformed field yields IllegalArgumentException (HTTP 400). */
public final class Requests {
    private Requests() {}

    @SuppressWarnings("unchecked")
    public static Map<String, Object> obj(Object o, String what) {
        if (o instanceof Map<?, ?> m) return (Map<String, Object>) m;
        throw new IllegalArgumentException(what + " must be a JSON object");
    }

    public static String str(Map<String, Object> m, String k, String def) {
        Object v = m.get(k);
        if (v == null) {
            if (def == null) throw new IllegalArgumentException("missing field: " + k);
            return def;
        }
        return v.toString();
    }

    public static BigDecimal dec(Map<String, Object> m, String k, BigDecimal def) {
        Object v = m.get(k);
        if (v == null) {
            if (def == null) throw new IllegalArgumentException("missing field: " + k);
            return def;
        }
        try {
            return v instanceof BigDecimal d ? d : new BigDecimal(v.toString());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("field " + k + " is not a number");
        }
    }

    public static BigDecimal optDec(Map<String, Object> m, String k) {
        return m.get(k) == null ? null : dec(m, k, null);
    }

    public static LocalDate date(Map<String, Object> m, String k) {
        return LocalDate.parse(str(m, k, null));
    }

    public static Bond bond(Object o) {
        Map<String, Object> m = obj(o, "bond");
        return new Bond(
                str(m, "id", "UNNAMED"),
                dec(m, "face", BigDecimal.valueOf(100)),
                dec(m, "couponRate", null),
                dec(m, "frequency", BigDecimal.valueOf(2)).intValueExact(),
                date(m, "issueDate"),
                date(m, "maturityDate"),
                DayCount.parse(str(m, "dayCount", "30/360")),
                BusinessDayConvention.parse(str(m, "businessDayConvention", "FOLLOWING")),
                dec(m, "redemptionPct", BigDecimal.valueOf(100)));
    }

    public static PricingRequest pricing(Object o) {
        Map<String, Object> m = obj(o, "request");
        return new PricingRequest(bond(m.get("bond")), date(m, "settlement"), optDec(m, "yield"), optDec(m, "cleanPrice"));
    }
}
