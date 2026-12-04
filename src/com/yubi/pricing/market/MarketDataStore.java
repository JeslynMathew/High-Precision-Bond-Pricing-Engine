package com.yubi.pricing.market;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Thread-safe curve registry. Curves are immutable, so readers always see a consistent snapshot. */
public final class MarketDataStore {
    private final ConcurrentHashMap<String, ZeroCurve> curves = new ConcurrentHashMap<>();

    public void put(String id, ZeroCurve curve) { curves.put(id, curve); }

    public Optional<ZeroCurve> get(String id) { return Optional.ofNullable(curves.get(id)); }
}
