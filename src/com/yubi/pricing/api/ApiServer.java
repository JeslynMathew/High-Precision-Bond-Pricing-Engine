package com.yubi.pricing.api;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.yubi.pricing.analytics.Elasticity;
import com.yubi.pricing.batch.BatchPricer;
import com.yubi.pricing.engine.CurveValuation;
import com.yubi.pricing.engine.PreparedBond;
import com.yubi.pricing.engine.PricingEngine;
import com.yubi.pricing.market.MarketDataStore;
import com.yubi.pricing.market.ZeroCurve;
import com.yubi.pricing.model.Bond;
import com.yubi.pricing.model.CashFlow;
import com.yubi.pricing.model.PricingRequest;
import com.yubi.pricing.model.Quote;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

/** REST facade over the engine using the JDK built-in HTTP server (zero third-party dependencies). */
public final class ApiServer {
    private static final int MAX_BODY = 8 * 1024 * 1024;
    private static final int MAX_BATCH = 100_000;

    private final PricingEngine engine = new PricingEngine();
    private final BatchPricer batch;
    private final MarketDataStore market = new MarketDataStore();

    public ApiServer(int pricingThreads) { this.batch = new BatchPricer(engine, pricingThreads); }

    @SuppressWarnings("serial")
    private static final class ApiException extends RuntimeException {
        final int status;
        ApiException(int status, String m) { super(m); this.status = status; }
    }

    public HttpServer start(int port) throws IOException {
        HttpServer s = HttpServer.create(new InetSocketAddress(port), 0);
        s.createContext("/", this::handle);
        s.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        s.start();
        return s;
    }

    private void handle(HttpExchange ex) throws IOException {
        int status = 200;
        Object body;
        try {
            body = route(ex.getRequestMethod(), ex.getRequestURI().getPath(), ex);
        } catch (ApiException e) {
            status = e.status;
            body = Map.of("error", e.getMessage());
        } catch (IllegalArgumentException | DateTimeException | ArithmeticException e) {
            status = 400;
            body = Map.of("error", String.valueOf(e.getMessage()));
        } catch (RuntimeException e) {
            status = 500;
            body = Map.of("error", "internal error");
        }
        byte[] out = Json.write(body).getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(status, out.length);
        try (var os = ex.getResponseBody()) { os.write(out); }
    }

    private Object route(String method, String path, HttpExchange ex) throws IOException {
        if (path.equals("/health") && method.equals("GET")) return Map.of("status", "UP");
        if (path.equals("/cashflows") && method.equals("POST")) return cashflows(readJson(ex));
        if (path.equals("/price") && method.equals("POST")) return price(readJson(ex));
        if (path.equals("/price/curve") && method.equals("POST")) return priceCurve(readJson(ex));
        if (path.equals("/batch") && method.equals("POST")) return batch(readJson(ex));
        if (path.equals("/elasticity/demand") && method.equals("POST")) return demand(readJson(ex));
        if (path.startsWith("/curves/") && method.equals("PUT")) return putCurve(path.substring(8), readJson(ex));
        boolean known = path.equals("/health") || path.equals("/cashflows") || path.equals("/price")
                || path.equals("/price/curve") || path.equals("/batch") || path.equals("/elasticity/demand")
                || path.startsWith("/curves/");
        throw new ApiException(known ? 405 : 404, known ? "method not allowed" : "not found");
    }

    private static Object readJson(HttpExchange ex) throws IOException {
        byte[] raw = ex.getRequestBody().readNBytes(MAX_BODY + 1);
        if (raw.length > MAX_BODY) throw new ApiException(413, "request body too large");
        return Json.parse(new String(raw, StandardCharsets.UTF_8));
    }

    private Object cashflows(Object json) {
        Bond b = Requests.bond(Requests.obj(json, "request").get("bond"));
        List<Object> rows = new ArrayList<>();
        for (CashFlow cf : engine.schedule(b)) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("paymentDate", cf.paymentDate().toString());
            r.put("accrualStart", cf.accrualStart().toString());
            r.put("accrualEnd", cf.accrualEnd().toString());
            r.put("interest", cf.interest().setScale(6, RoundingMode.HALF_EVEN));
            r.put("principal", cf.principal().setScale(6, RoundingMode.HALF_EVEN));
            r.put("total", cf.total().setScale(6, RoundingMode.HALF_EVEN));
            rows.add(r);
        }
        return Map.of("bondId", b.id(), "cashFlows", rows);
    }

    private Object price(Object json) {
        Quote q = engine.quote(Requests.pricing(json));
        if (q.error() != null) throw new ApiException(422, q.error());
        return q.toMap();
    }

    private Object batch(Object json) {
        Object list = Requests.obj(json, "request").get("requests");
        if (!(list instanceof List<?> l)) throw new IllegalArgumentException("requests must be an array");
        if (l.size() > MAX_BATCH) throw new ApiException(413, "batch too large (max " + MAX_BATCH + ")");
        // A malformed row is reported in its own slot; it never fails the whole batch.
        List<PricingRequest> ok = new ArrayList<>();
        Quote[] slots = new Quote[l.size()];
        int[] where = new int[l.size()];
        for (int i = 0; i < l.size(); i++) {
            try {
                where[i] = ok.size();
                ok.add(Requests.pricing(l.get(i)));
            } catch (RuntimeException e) {
                where[i] = -1;
                slots[i] = Quote.failed("row-" + i, null, "InvalidRequest: " + e.getMessage());
            }
        }
        List<Quote> priced = batch.priceAll(ok);
        List<Object> out = new ArrayList<>(l.size());
        for (int i = 0; i < l.size(); i++) out.add((where[i] >= 0 ? priced.get(where[i]) : slots[i]).toMap());
        return Map.of("count", l.size(), "quotes", out);
    }

    private Object putCurve(String id, Object json) {
        Object pts = Requests.obj(json, "curve").get("points");
        if (!(pts instanceof List<?> l)) throw new IllegalArgumentException("points must be an array");
        List<BigDecimal> t = new ArrayList<>();
        List<BigDecimal> r = new ArrayList<>();
        for (Object p : l) {
            Map<String, Object> m = Requests.obj(p, "point");
            t.add(Requests.dec(m, "tenor", null));
            r.add(Requests.dec(m, "rate", null));
        }
        market.put(id, new ZeroCurve(t, r));
        return Map.of("curveId", id, "points", l.size());
    }

    private Object priceCurve(Object json) {
        Map<String, Object> m = Requests.obj(json, "request");
        String curveId = Requests.str(m, "curveId", null);
        ZeroCurve curve = market.get(curveId).orElseThrow(() -> new ApiException(404, "unknown curve: " + curveId));
        Bond b = Requests.bond(m.get("bond"));
        PreparedBond pb = engine.prepare(b, Requests.date(m, "settlement"));
        CurveValuation v = engine.priceFromCurve(pb, curve, Requests.dec(m, "spread", BigDecimal.ZERO));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("bondId", b.id());
        out.put("cleanPrice", v.cleanPrice().setScale(6, RoundingMode.HALF_EVEN));
        out.put("dirtyPrice", v.dirtyPrice().setScale(6, RoundingMode.HALF_EVEN));
        out.put("accruedInterest", v.accrued().setScale(6, RoundingMode.HALF_EVEN));
        return out;
    }

    private Object demand(Object json) {
        Object o = Requests.obj(json, "request").get("observations");
        if (!(o instanceof List<?> l)) throw new IllegalArgumentException("observations must be an array");
        List<Elasticity.Observation> obs = new ArrayList<>();
        for (Object x : l) {
            Map<String, Object> m = Requests.obj(x, "observation");
            obs.add(new Elasticity.Observation(Requests.dec(m, "price", null), Requests.dec(m, "quantity", null)));
        }
        Elasticity.DemandElasticity d = Elasticity.estimateDemand(obs);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("elasticity", d.elasticity().setScale(8, RoundingMode.HALF_EVEN));
        out.put("rSquared", d.rSquared().setScale(8, RoundingMode.HALF_EVEN));
        out.put("observations", d.observations());
        return out;
    }
}
