package com.yubi.pricing;

import static com.yubi.testkit.Assert.eq;
import static com.yubi.testkit.Assert.isTrue;

import com.yubi.pricing.batch.BatchPricer;
import com.yubi.pricing.data.SyntheticData;
import com.yubi.pricing.engine.PricingEngine;
import com.yubi.pricing.model.PricingRequest;
import com.yubi.pricing.model.Quote;
import com.yubi.testkit.Test;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class ConcurrencyTest {
    private final PricingEngine engine = new PricingEngine();

    @Test
    public void batchResultsAreIdenticalForAnyThreadCount_andPreserveOrder() {
        List<PricingRequest> reqs = SyntheticData.generate(1200, 99);
        List<Quote> serial = new ArrayList<>();
        for (PricingRequest r : reqs) serial.add(engine.quote(r));
        for (int threads : new int[] {1, 2, 3, 8, 16}) {
            try (BatchPricer bp = new BatchPricer(engine, threads)) {
                List<Quote> par = bp.priceAll(reqs);
                eq(serial, par, "identical full-precision results with " + threads + " threads");
                for (int i = 0; i < reqs.size(); i += 97) eq(reqs.get(i).bond().id(), par.get(i).bondId(), "order preserved");
            }
        }
    }

    @Test
    public void oneBadRequestNeverPoisonsTheBatch() {
        List<PricingRequest> reqs = new ArrayList<>(SyntheticData.generate(300, 3));
        PricingRequest bad = new PricingRequest(reqs.get(10).bond(), reqs.get(10).bond().maturityDate().plusDays(5),
                new BigDecimal("0.05"), null);
        reqs.set(10, bad);
        reqs.set(200, new PricingRequest(reqs.get(200).bond(), reqs.get(200).settlement(), new BigDecimal("-100"), null));
        try (BatchPricer bp = new BatchPricer(engine, 4)) {
            List<Quote> out = bp.priceAll(reqs);
            isTrue(out.get(10).error() != null, "bad settlement isolated");
            isTrue(out.get(200).error() != null, "bad yield isolated");
            long ok = out.stream().filter(q -> q.error() == null).count();
            eq(298L, ok, "all other 298 requests succeeded");
        }
    }

    @Test
    public void engineIsSafeUnderHammeringFromManyThreads() throws Exception {
        List<PricingRequest> reqs = SyntheticData.generate(40, 1);
        List<Quote> expected = new ArrayList<>();
        for (PricingRequest r : reqs) expected.add(engine.quote(r));
        int workers = 12;
        ExecutorService ex = Executors.newFixedThreadPool(workers);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Boolean>> fs = new ArrayList<>();
        for (int w = 0; w < workers; w++) {
            fs.add(ex.submit(() -> {
                go.await();
                for (int rep = 0; rep < 25; rep++) {
                    for (int i = 0; i < reqs.size(); i++) {
                        if (!engine.quote(reqs.get(i)).equals(expected.get(i))) return false;
                    }
                }
                return true;
            }));
        }
        go.countDown();
        for (Future<Boolean> f : fs) isTrue(f.get(), "a concurrent call returned a different result");
        ex.shutdown();
    }

    @Test
    public void emptyBatchIsFine() {
        try (BatchPricer bp = new BatchPricer(engine, 2)) {
            eq(0, bp.priceAll(List.of()).size(), "empty batch");
        }
    }
}
