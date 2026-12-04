package com.yubi.pricing.bench;

import com.yubi.pricing.batch.BatchPricer;
import com.yubi.pricing.data.SyntheticData;
import com.yubi.pricing.engine.PricingEngine;
import com.yubi.pricing.model.PricingRequest;
import com.yubi.pricing.model.Quote;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Latency percentiles (single thread), multi-thread throughput, determinism hash and round-trip error. */
public final class Benchmark {
    private Benchmark() {}

    public static Map<String, Object> run(int n, long seed) {
        PricingEngine engine = new PricingEngine();
        List<PricingRequest> yieldReqs = SyntheticData.generate(n, seed);

        // JIT warm-up (results discarded)
        for (int i = 0; i < Math.min(n, 3000); i++) engine.quote(yieldReqs.get(i));

        int sample = Math.min(n, 10_000);
        long[] latPrice = new long[sample];
        for (int i = 0; i < sample; i++) {
            long t0 = System.nanoTime();
            engine.quote(yieldReqs.get(i));
            latPrice[i] = System.nanoTime() - t0;
        }

        // Round trip: price -> clean price -> solve yield again
        List<Quote> priced = engine.quote(yieldReqs.get(0)) == null ? List.of() : priceSerial(engine, yieldReqs);
        List<PricingRequest> priceReqs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Quote q = priced.get(i);
            if (q.error() == null) {
                priceReqs.add(new PricingRequest(yieldReqs.get(i).bond(), yieldReqs.get(i).settlement(), null, q.cleanPrice()));
            }
        }
        long[] latSolve = new long[Math.min(sample, priceReqs.size())];
        BigDecimal maxErr = BigDecimal.ZERO;
        int solveFailures = 0;
        int k = 0;
        for (int i = 0; i < n && k < latSolve.length; i++) {
            if (priced.get(i).error() != null) continue;
            PricingRequest pr = priceReqs.get(k);
            long t0 = System.nanoTime();
            Quote s = engine.quote(pr);
            latSolve[k++] = System.nanoTime() - t0;
            if (s.error() != null) { solveFailures++; continue; }
            maxErr = maxErr.max(s.yield().subtract(yieldReqs.get(i).yield()).abs());
        }

        int cores = Runtime.getRuntime().availableProcessors();
        int[] threadCounts = cores == 1 ? new int[] {1} : new int[] {1, cores};
        List<Object> throughput = new ArrayList<>();
        String reference = null;
        boolean deterministic = true;
        for (int tc : threadCounts) {
            try (BatchPricer bp = new BatchPricer(engine, tc)) {
                bp.priceAll(yieldReqs.subList(0, Math.min(n, 2000)));          // pool warm-up
                long t0 = System.nanoTime();
                List<Quote> res = bp.priceAll(yieldReqs);
                double secs = (System.nanoTime() - t0) / 1e9;
                String h = digest(res);
                if (reference == null) reference = h; else deterministic &= reference.equals(h);
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("threads", tc);
                row.put("quotes", n);
                row.put("seconds", round(secs, 3));
                row.put("quotesPerSecond", Math.round(n / secs));
                row.put("resultSha256", h.substring(0, 16));
                throughput.add(row);
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("environment", Map.of(
                "java", System.getProperty("java.version"),
                "os", System.getProperty("os.name") + " " + System.getProperty("os.arch"),
                "availableProcessors", cores,
                "workloadSize", n,
                "seed", seed));
        out.put("priceFromYieldLatencyMicros", percentiles(latPrice));
        out.put("yieldFromPriceLatencyMicros", percentiles(latSolve));
        out.put("throughput", throughput);
        out.put("deterministicAcrossThreadCounts", deterministic);
        out.put("roundTripMaxAbsYieldError", maxErr.round(new java.math.MathContext(3)).toString());
        out.put("roundTripSolveFailures", solveFailures);
        out.put("pricingFailuresInWorkload", priced.stream().filter(q -> q.error() != null).count());
        return out;
    }

    private static List<Quote> priceSerial(PricingEngine e, List<PricingRequest> reqs) {
        List<Quote> out = new ArrayList<>(reqs.size());
        for (PricingRequest r : reqs) out.add(e.quote(r));
        return out;
    }

    private static Map<String, Object> percentiles(long[] nanos) {
        long[] s = Arrays.copyOf(nanos, nanos.length);
        Arrays.sort(s);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("samples", s.length);
        m.put("p50", round(s[(int) (0.50 * (s.length - 1))] / 1000.0, 1));
        m.put("p95", round(s[(int) (0.95 * (s.length - 1))] / 1000.0, 1));
        m.put("p99", round(s[(int) (0.99 * (s.length - 1))] / 1000.0, 1));
        m.put("max", round(s[s.length - 1] / 1000.0, 1));
        return m;
    }

    private static double round(double v, int places) {
        return BigDecimal.valueOf(v).setScale(places, RoundingMode.HALF_EVEN).doubleValue();
    }

    private static String digest(List<Quote> quotes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (Quote q : quotes) md.update(q.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
