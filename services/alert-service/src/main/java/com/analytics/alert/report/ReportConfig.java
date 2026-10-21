package com.analytics.alert.report;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
class ReportConfig {

    /** The time reports are scheduled by;. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
