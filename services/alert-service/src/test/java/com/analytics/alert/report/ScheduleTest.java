package com.analytics.alert.report;

import com.analytics.alert.report.Schedule.Frequency;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScheduleTest {

    private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");
    private static final LocalTime NINE = LocalTime.of(9, 0);

    @Test
    void dailyReportsGoOutAtTheTimeInTheOwnersZone() {
        Schedule daily = new Schedule(Frequency.DAILY, NINE, null, null, KOLKATA);
        // 08:00 in Kolkata (02:30 UTC): later the same day
        assertThat(daily.nextAfter(Instant.parse("2026-10-21T02:30:00Z"))).isEqualTo("2026-10-21T03:30:00Z");
        // exactly at the time: the next day, so it is never sent twice
        assertThat(daily.nextAfter(Instant.parse("2026-10-21T03:30:00Z"))).isEqualTo("2026-10-22T03:30:00Z");
        assertThat(daily.describe()).isEqualTo("Every day at 09:00 (Asia/Kolkata)");
    }

    @Test
    void weekdayReportsSkipTheWeekend() {
        Schedule weekdays = new Schedule(Frequency.WEEKDAYS, NINE, null, null, KOLKATA);
        // Friday 23 Oct 2026 after 09:00 → Monday 26 Oct
        assertThat(weekdays.nextAfter(Instant.parse("2026-10-23T05:00:00Z"))).isEqualTo("2026-10-26T03:30:00Z");
    }

    @Test
    void weeklyAndMonthlyReportsUseTheirDay() {
        Schedule mondays = new Schedule(Frequency.WEEKLY, NINE, 1, null, KOLKATA);
        assertThat(mondays.nextAfter(Instant.parse("2026-10-21T00:00:00Z"))).isEqualTo("2026-10-26T03:30:00Z");
        assertThat(mondays.describe()).isEqualTo("Every Monday at 09:00 (Asia/Kolkata)");

        Schedule monthly = new Schedule(Frequency.MONTHLY, NINE, null, 1, KOLKATA);
        assertThat(monthly.nextAfter(Instant.parse("2026-10-21T00:00:00Z"))).isEqualTo("2026-11-01T03:30:00Z");
        assertThat(monthly.describe()).isEqualTo("On the 1st of every month at 09:00 (Asia/Kolkata)");
        assertThat(Schedule.ordinal(22)).isEqualTo("22nd");
        assertThat(Schedule.ordinal(13)).isEqualTo("13th");
    }

    @Test
    void daylightSavingTimeKeepsTheLocalTime() {
        ZoneId newYork = ZoneId.of("America/New_York");
        Schedule daily = new Schedule(Frequency.DAILY, NINE, null, null, newYork);
        // Clocks go back on 1 Nov 2026: 09:00 is 13:00 UTC before and 14:00 UTC after
        assertThat(daily.nextAfter(Instant.parse("2026-10-31T14:00:00Z"))).isEqualTo("2026-11-01T14:00:00Z");
        assertThat(daily.nextAfter(Instant.parse("2026-10-30T14:00:00Z"))).isEqualTo("2026-10-31T13:00:00Z");
    }

    @Test
    void weeklyNeedsADayAndMonthlyADayUpTo28() {
        assertThatThrownBy(() -> new Schedule(Frequency.WEEKLY, NINE, null, null, KOLKATA)).hasMessage("Choose the day of the week.");
        assertThatThrownBy(() -> new Schedule(Frequency.MONTHLY, NINE, null, 31, KOLKATA))
                .hasMessage("Choose a day of the month from 1 to 28.");
        // Days that do not apply are dropped
        assertThat(new Schedule(Frequency.DAILY, NINE, 3, 5, KOLKATA).dayOfWeek()).isNull();
    }
}
