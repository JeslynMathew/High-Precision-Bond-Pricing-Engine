package com.yubi.testkit;

import java.math.BigDecimal;
import java.util.Objects;

public final class Assert {
    private Assert() {}

    public interface Thrower { void run() throws Throwable; }

    public static void isTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    public static void eq(Object expected, Object actual, String msg) {
        if (!Objects.equals(expected, actual)) throw new AssertionError(msg + ": expected <" + expected + "> but was <" + actual + ">");
    }

    /** |actual - expected| <= tol, all as exact decimals. */
    public static void close(BigDecimal actual, String expected, String tol, String msg) {
        BigDecimal diff = actual.subtract(new BigDecimal(expected)).abs();
        if (diff.compareTo(new BigDecimal(tol)) > 0) {
            throw new AssertionError(msg + ": expected " + expected + " +/- " + tol + " but was " + actual.toPlainString());
        }
    }

    public static void closeTo(BigDecimal actual, BigDecimal expected, String tol, String msg) {
        close(actual, expected.toPlainString(), tol, msg);
    }

    public static <T extends Throwable> T throwsOf(Class<T> type, Thrower t, String msg) {
        try {
            t.run();
        } catch (Throwable e) {
            if (type.isInstance(e)) return type.cast(e);
            throw new AssertionError(msg + ": expected " + type.getSimpleName() + " but got " + e, e);
        }
        throw new AssertionError(msg + ": expected " + type.getSimpleName() + " but nothing was thrown");
    }
}
