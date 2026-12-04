package com.yubi.pricing;

import static com.yubi.testkit.Assert.eq;
import static com.yubi.testkit.Assert.throwsOf;

import com.yubi.pricing.api.Json;
import com.yubi.testkit.Test;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public class JsonTest {
    @Test
    public void parsesNumbersWithoutLosingPrecision() {
        Map<?, ?> m = (Map<?, ?>) Json.parse("{\"y\": 0.0650000000000000000000001, \"n\": -12e2}");
        eq(new BigDecimal("0.0650000000000000000000001"), m.get("y"), "exact decimal");
        eq(0, new BigDecimal("-1200").compareTo((BigDecimal) m.get("n")), "exponent form");
    }

    @Test
    public void roundTripsNestedStructures() {
        String src = "{\"a\":[1,2,{\"b\":\"x\\ny\\\"q\"}],\"t\":true,\"f\":false,\"z\":null}";
        eq(src, Json.write(Json.parse(src)), "write(parse(x)) == x");
        eq(List.of(), Json.parse("[]"), "empty array");
    }

    @Test
    public void rejectsMalformedInput() {
        for (String bad : new String[] {"{", "[1,", "{\"a\" 1}", "{\"a\":}", "nul", "\"abc", "{\"a\":1} extra", "[1 2]", "{'a':1}", "--1", ""}) {
            throwsOf(IllegalArgumentException.class, () -> Json.parse(bad), "should reject: " + bad);
        }
    }

    @Test
    public void rejectsPathologicalNesting() {
        throwsOf(IllegalArgumentException.class, () -> Json.parse("[".repeat(500) + "]".repeat(500)), "deep nesting");
    }
}
