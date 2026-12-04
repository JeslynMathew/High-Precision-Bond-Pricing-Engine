package com.yubi.pricing.batch;

import com.yubi.pricing.engine.PricingEngine;
import com.yubi.pricing.model.PricingRequest;
import com.yubi.pricing.model.Quote;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Prices requests on a fixed pool. Each task owns a disjoint slice of the output array (no shared mutable
 * state, no locks); Future.get() gives the happens-before edge. Output order == input order, and results
 * are bit-identical for any thread count because the engine is a pure function of its input.
 */
public final class BatchPricer implements AutoCloseable {
    private static final int CHUNK = 128;
    private final PricingEngine engine;
    private final ExecutorService pool;
    private final int threads;

    public BatchPricer(PricingEngine engine, int threads) {
        if (threads < 1) throw new IllegalArgumentException("threads must be >= 1");
        this.engine = engine;
        this.threads = threads;
        AtomicInteger n = new AtomicInteger();
        this.pool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "pricer-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
    }

    public int threads() { return threads; }

    public List<Quote> priceAll(List<PricingRequest> requests) {
        int n = requests.size();
        Quote[] out = new Quote[n];
        List<Future<?>> futures = new ArrayList<>();
        for (int from = 0; from < n; from += CHUNK) {
            final int lo = from;
            final int hi = Math.min(n, from + CHUNK);
            futures.add(pool.submit(() -> {
                for (int i = lo; i < hi; i++) out[i] = engine.quote(requests.get(i));
            }));
        }
        for (Future<?> f : futures) {
            try {
                f.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("batch interrupted", e);
            } catch (ExecutionException e) {
                throw new IllegalStateException("batch worker failed", e.getCause());
            }
        }
        return List.of(out);
    }

    @Override
    public void close() { pool.shutdown(); }
}
