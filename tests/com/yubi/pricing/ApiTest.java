package com.yubi.pricing;

import static com.yubi.testkit.Assert.close;
import static com.yubi.testkit.Assert.eq;
import static com.yubi.testkit.Assert.isTrue;

import com.sun.net.httpserver.HttpServer;
import com.yubi.pricing.api.ApiServer;
import com.yubi.pricing.api.Json;
import com.yubi.testkit.Test;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

public class ApiTest {
    private static final String BOND = "{\"id\":\"XL\",\"face\":100,\"couponRate\":0.0575,\"frequency\":2,"
            + "\"issueDate\":\"2007-11-15\",\"maturityDate\":\"2017-11-15\",\"dayCount\":\"30/360\",\"businessDayConvention\":\"NONE\"}";

    private record Resp(int status, Object body) {}

    private Resp call(HttpServer s, String method, String path, String body) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + s.getAddress().getPort() + path));
        b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        HttpResponse<String> r = HttpClient.newHttpClient().send(b.build(), HttpResponse.BodyHandlers.ofString());
        return new Resp(r.statusCode(), Json.parse(r.body()));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> m(Object o) { return (Map<String, Object>) o; }

    @Test
    public void endpoints() throws Exception {
        ApiServer api = new ApiServer(2);
        HttpServer s = api.start(0);
        try {
            eq(200, call(s, "GET", "/health", null).status(), "health");

            Resp p = call(s, "POST", "/price", "{\"bond\":" + BOND + ",\"settlement\":\"2008-02-15\",\"yield\":0.065}");
            eq(200, p.status(), "price status");
            close((BigDecimal) m(p.body()).get("cleanPrice"), "94.634362", "0", "Excel-parity clean price through the API");

            Resp y = call(s, "POST", "/price", "{\"bond\":" + BOND + ",\"settlement\":\"2008-02-15\",\"cleanPrice\":94.634362}");
            eq(200, y.status(), "yield status");
            close((BigDecimal) m(y.body()).get("yield"), "0.065", "1e-8", "yield from price");

            Resp cf = call(s, "POST", "/cashflows", "{\"bond\":" + BOND + "}");
            eq(20, ((List<?>) m(cf.body()).get("cashFlows")).size(), "20 cash flows");

            Resp batch = call(s, "POST", "/batch", "{\"requests\":[{\"bond\":" + BOND + ",\"settlement\":\"2008-02-15\",\"yield\":0.065},"
                    + "{\"bond\":" + BOND + ",\"settlement\":\"2030-02-15\",\"yield\":0.065},{\"nonsense\":1}]}");
            eq(200, batch.status(), "batch status");
            List<?> quotes = (List<?>) m(batch.body()).get("quotes");
            eq(3, quotes.size(), "3 slots");
            isTrue(m(quotes.get(0)).get("error") == null, "row 0 ok");
            isTrue(m(quotes.get(1)).get("error") != null, "row 1 rejected in place");
            isTrue(m(quotes.get(2)).get("error") != null, "row 2 malformed in place");

            eq(200, call(s, "PUT", "/curves/INR", "{\"points\":[{\"tenor\":1,\"rate\":0.06},{\"tenor\":10,\"rate\":0.07}]}").status(), "put curve");
            Resp cv = call(s, "POST", "/price/curve", "{\"bond\":" + BOND + ",\"settlement\":\"2008-02-15\",\"curveId\":\"INR\",\"spread\":0.001}");
            eq(200, cv.status(), "curve pricing");
            eq(404, call(s, "POST", "/price/curve", "{\"bond\":" + BOND + ",\"settlement\":\"2008-02-15\",\"curveId\":\"NOPE\"}").status(), "unknown curve");

            Resp el = call(s, "POST", "/elasticity/demand", "{\"observations\":[{\"price\":98,\"quantity\":1100},{\"price\":100,\"quantity\":1000},{\"price\":102,\"quantity\":905}]}");
            eq(200, el.status(), "elasticity");
            isTrue(((BigDecimal) m(el.body()).get("elasticity")).signum() < 0, "negative demand elasticity");
        } finally {
            s.stop(0);
        }
    }

    @Test
    public void errorHandling() throws Exception {
        ApiServer api = new ApiServer(1);
        HttpServer s = api.start(0);
        try {
            eq(400, call(s, "POST", "/price", "{not json").status(), "malformed JSON -> 400");
            eq(400, call(s, "POST", "/price", "{\"bond\":" + BOND + ",\"settlement\":\"2008-02-15\"}").status(), "neither yield nor price -> 400");
            eq(400, call(s, "POST", "/price", "{\"bond\":{\"couponRate\":\"abc\"},\"settlement\":\"2008-02-15\",\"yield\":0.1}").status(), "bad number -> 400");
            eq(400, call(s, "POST", "/price", "{\"bond\":" + BOND + ",\"settlement\":\"15/02/2008\",\"yield\":0.1}").status(), "bad date -> 400");
            eq(422, call(s, "POST", "/price", "{\"bond\":" + BOND + ",\"settlement\":\"2030-01-01\",\"yield\":0.1}").status(), "settle after maturity -> 422");
            eq(404, call(s, "GET", "/nope", null).status(), "unknown path");
            eq(405, call(s, "GET", "/price", null).status(), "wrong method");
        } finally {
            s.stop(0);
        }
    }
}
