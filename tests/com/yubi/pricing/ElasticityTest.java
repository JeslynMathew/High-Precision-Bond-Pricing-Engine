package com.yubi.pricing;

import static com.yubi.testkit.Assert.close;
import static com.yubi.testkit.Assert.throwsOf;

import com.yubi.pricing.analytics.Elasticity;
import com.yubi.pricing.analytics.Elasticity.Observation;
import com.yubi.pricing.math.BigMath;
import com.yubi.testkit.Test;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

public class ElasticityTest {
    @Test
    public void recoversKnownConstantElasticity() {
        // Q = 5000 * P^-1.5  =>  ln Q = ln 5000 - 1.5 ln P
        List<Observation> obs = new ArrayList<>();
        for (String p : new String[] {"90", "95", "98.5", "100", "103", "107", "112"}) {
            BigDecimal price = new BigDecimal(p);
            BigDecimal q = new BigDecimal("5000").multiply(BigMath.exp(BigMath.ln(price).multiply(new BigDecimal("-1.5"))), BigMath.MC);
            obs.add(new Observation(price, q));
        }
        var d = Elasticity.estimateDemand(obs);
        close(d.elasticity(), "-1.5", "1e-30", "elasticity");
        close(d.rSquared(), "1", "1e-30", "perfect fit");
    }

    @Test
    public void rejectsUnidentifiedOrInvalidData() {
        List<Observation> flat = List.of(new Observation(new BigDecimal("100"), new BigDecimal("10")),
                new Observation(new BigDecimal("100"), new BigDecimal("12")), new Observation(new BigDecimal("100"), new BigDecimal("9")));
        throwsOf(IllegalArgumentException.class, () -> Elasticity.estimateDemand(flat), "no price variation");
        throwsOf(IllegalArgumentException.class, () -> Elasticity.estimateDemand(flat.subList(0, 2)), "too few observations");
        List<Observation> neg = List.of(new Observation(new BigDecimal("1"), new BigDecimal("1")),
                new Observation(new BigDecimal("2"), new BigDecimal("-1")), new Observation(new BigDecimal("3"), new BigDecimal("1")));
        throwsOf(IllegalArgumentException.class, () -> Elasticity.estimateDemand(neg), "non-positive quantity");
    }
}
