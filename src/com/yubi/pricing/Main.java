package com.yubi.pricing;

import com.sun.net.httpserver.HttpServer;
import com.yubi.pricing.api.ApiServer;
import com.yubi.pricing.api.Json;
import com.yubi.pricing.bench.Benchmark;
import com.yubi.pricing.data.CsvLoader;
import com.yubi.pricing.engine.PricingEngine;
import com.yubi.pricing.model.PricingRequest;
import com.yubi.pricing.model.Quote;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Entry point: {@code demo [csv] [benchSize]} (default) or {@code serve [port]}. */
public final class Main {
    private Main() {}

    public static void main(String[] args) throws Exception {
        String mode = args.length == 0 ? "demo" : args[0];
        switch (mode) {
            case "demo" -> demo(args.length > 1 ? args[1] : "data/sample_bonds.csv",
                    args.length > 2 ? Integer.parseInt(args[2]) : 20_000);
            case "serve" -> serve(args.length > 1 ? Integer.parseInt(args[1]) : 8080);
            default -> {
                System.err.println("usage: demo [csv] [benchSize] | serve [port]");
                System.exit(2);
            }
        }
    }

    private static void demo(String csv, int benchSize) throws IOException {
        Path out = Path.of("out");
        Files.createDirectories(out);
        List<PricingRequest> reqs = CsvLoader.load(Path.of(csv));
        PricingEngine engine = new PricingEngine();

        System.out.println("=== Yubi Bond Pricing Engine :: sample evaluation (" + reqs.size() + " bonds) ===");
        System.out.printf("%-24s %-17s %9s %11s %11s %9s %8s %9s%n",
                "BOND", "MODE", "YIELD%", "CLEAN", "DIRTY", "ACCRUED", "MODDUR", "DV01");
        List<String> csvOut = new ArrayList<>();
        csvOut.add("bond_id,settlement,mode,yield,clean_price,dirty_price,accrued,mod_duration,convexity,dv01,error");
        int failures = 0;
        for (PricingRequest r : reqs) {
            Quote q = engine.quote(r);
            if (q.error() != null) {
                failures++;
                System.out.printf("%-24s REJECTED: %s%n", q.bondId(), q.error());
                csvOut.add(q.bondId() + "," + q.settlement() + ",,,,,,,,,\"" + q.error() + "\"");
                continue;
            }
            Map<String, Object> m = q.toMap();
            System.out.printf("%-24s %-17s %9.4f %11s %11s %9s %8s %9s%n", q.bondId(), q.mode(),
                    q.yield().doubleValue() * 100, m.get("cleanPrice"), m.get("dirtyPrice"),
                    m.get("accruedInterest"), m.get("modifiedDuration"), m.get("dv01"));
            csvOut.add(String.join(",", q.bondId(), q.settlement().toString(), q.mode(), m.get("yield").toString(),
                    m.get("cleanPrice").toString(), m.get("dirtyPrice").toString(), m.get("accruedInterest").toString(),
                    m.get("modifiedDuration").toString(), m.get("convexity").toString(), m.get("dv01").toString(), ""));
        }
        Files.write(out.resolve("results.csv"), csvOut);
        System.out.println("rejected rows (isolated, did not affect others): " + failures);

        System.out.println("\n=== Benchmark (" + benchSize + " synthetic bonds, seed 42) ===");
        Map<String, Object> bench = Benchmark.run(benchSize, 42L);
        String json = Json.write(bench);
        Files.writeString(out.resolve("benchmark.json"), json);
        System.out.println(json.replace("},", "},\n").replace("],", "],\n"));
        System.out.println("\nWrote out/results.csv and out/benchmark.json");
    }

    private static void serve(int port) throws IOException {
        ApiServer api = new ApiServer(Runtime.getRuntime().availableProcessors());
        HttpServer s = api.start(port);
        System.out.println("Listening on http://localhost:" + s.getAddress().getPort()
                + "  (POST /price /batch /cashflows /price/curve /elasticity/demand, PUT /curves/{id}, GET /health)");
    }
}
