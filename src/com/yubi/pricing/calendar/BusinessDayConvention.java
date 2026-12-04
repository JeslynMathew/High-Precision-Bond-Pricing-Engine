package com.yubi.pricing.calendar;

import java.time.LocalDate;
import java.util.Locale;

public enum BusinessDayConvention {
    NONE, FOLLOWING, MODIFIED_FOLLOWING, PRECEDING;

    public static BusinessDayConvention parse(String s) {
        if (s == null) throw new IllegalArgumentException("businessDayConvention is required");
        return valueOf(s.trim().toUpperCase(Locale.ROOT).replace(' ', '_'));
    }

    public LocalDate adjust(LocalDate d, HolidayCalendar cal) {
        switch (this) {
            case NONE:
                return d;
            case FOLLOWING:
                return roll(d, cal, 1);
            case PRECEDING:
                return roll(d, cal, -1);
            default: {
                LocalDate f = roll(d, cal, 1);
                return f.getMonth() == d.getMonth() ? f : roll(d, cal, -1);
            }
        }
    }

    private static LocalDate roll(LocalDate d, HolidayCalendar cal, int step) {
        LocalDate x = d;
        while (!cal.isBusinessDay(x)) x = x.plusDays(step);
        return x;
    }
}
