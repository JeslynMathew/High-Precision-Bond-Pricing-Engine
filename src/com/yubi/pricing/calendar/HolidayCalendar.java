package com.yubi.pricing.calendar;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;

/** Immutable business-day calendar: Saturdays/Sundays plus an explicit holiday set. */
public final class HolidayCalendar {
    public static final HolidayCalendar WEEKENDS_ONLY = new HolidayCalendar(Set.of());

    private final Set<LocalDate> holidays;

    public HolidayCalendar(Set<LocalDate> holidays) { this.holidays = Set.copyOf(holidays); }

    public boolean isBusinessDay(LocalDate d) {
        DayOfWeek w = d.getDayOfWeek();
        return w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY && !holidays.contains(d);
    }
}
