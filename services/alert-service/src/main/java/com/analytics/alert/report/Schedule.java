package com.analytics.alert.report;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.Locale;

/**
 * When a report goes out: every day, every weekday, one day a week or one day a month, at a time of
 * day in the owner's time zone. Daylight saving time is handled by the time zone: a time that does
 * not exist that day (clocks go forward) moves forward by the gap.
 */
public record Schedule(Frequency frequency, LocalTime time, Integer dayOfWeek, Integer dayOfMonth, ZoneId zone) {

    public enum Frequency { DAILY, WEEKDAYS, WEEKLY, MONTHLY }

    public Schedule {
        if (frequency == Frequency.WEEKLY && (dayOfWeek == null || dayOfWeek < 1 || dayOfWeek > 7)) {
            throw new IllegalArgumentException("Choose the day of the week.");
        }
        if (frequency == Frequency.MONTHLY && (dayOfMonth == null || dayOfMonth < 1 || dayOfMonth > 28)) {
            throw new IllegalArgumentException("Choose a day of the month from 1 to 28.");
        }
        dayOfWeek = frequency == Frequency.WEEKLY ? dayOfWeek : null;
        dayOfMonth = frequency == Frequency.MONTHLY ? dayOfMonth : null;
    }

    /** The first send time strictly after {@code after}. */
    public Instant nextAfter(Instant after) {
        LocalDate day = after.atZone(zone).toLocalDate();
        for (int i = 0; i < 400; i++, day = day.plusDays(1)) {
            if (!runsOn(day)) {
                continue;
            }
            Instant candidate = ZonedDateTime.of(day, time, zone).toInstant();
            if (candidate.isAfter(after)) {
                return candidate;
            }
        }
        throw new IllegalStateException("No send time found for " + this);
    }

    boolean runsOn(LocalDate day) {
        return switch (frequency) {
            case DAILY -> true;
            case WEEKDAYS -> day.getDayOfWeek().getValue() <= 5;
            case WEEKLY -> day.getDayOfWeek().getValue() == dayOfWeek;
            case MONTHLY -> day.getDayOfMonth() == dayOfMonth;
        };
    }

    /** E.g. "Every Monday at 09:00 (Asia/Kolkata)". */
    public String describe() {
        String at = " at " + time + " (" + zone.getId() + ")";
        return switch (frequency) {
            case DAILY -> "Every day" + at;
            case WEEKDAYS -> "Every weekday" + at;
            case WEEKLY -> "Every " + DayOfWeek.of(dayOfWeek).getDisplayName(TextStyle.FULL, Locale.ENGLISH) + at;
            case MONTHLY -> "On the " + ordinal(dayOfMonth) + " of every month" + at;
        };
    }

    static String ordinal(int n) {
        String suffix = (n % 100 >= 11 && n % 100 <= 13) ? "th" : switch (n % 10) {
            case 1 -> "st";
            case 2 -> "nd";
            case 3 -> "rd";
            default -> "th";
        };
        return n + suffix;
    }
}
