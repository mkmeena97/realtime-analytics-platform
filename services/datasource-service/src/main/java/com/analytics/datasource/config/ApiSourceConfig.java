package com.analytics.datasource.config;

import com.analytics.datasource.api.ApiFetcher;
import com.analytics.datasource.api.ApiLoader;
import com.analytics.datasource.api.ApiSourceProperties;
import com.analytics.datasource.api.UrlGuard;
import com.analytics.datasource.ingest.ParquetConverter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableConfigurationProperties(ApiSourceProperties.class)
public class ApiSourceConfig {

    public static final String REFRESH_EXECUTOR = "refreshExecutor";

    private static final Logger log = LoggerFactory.getLogger(ApiSourceConfig.class);

    @Bean
    UrlGuard urlGuard(ApiSourceProperties properties) {
        if (properties.allowPrivateNetworks()) {
            log.warn("API sources may call private and internal network addresses. Use this only for local development.");
        }
        return new UrlGuard(properties.allowPrivateNetworks());
    }

    @Bean
    ApiFetcher apiFetcher(UrlGuard guard, ApiSourceProperties properties) {
        return new ApiFetcher(guard, properties.maxResponseBytes(), properties.connectTimeout(), properties.requestTimeout());
    }

    @Bean
    ApiLoader apiLoader(ApiFetcher fetcher, ParquetConverter converter) {
        return new ApiLoader(fetcher, converter);
    }

    @Bean(name = REFRESH_EXECUTOR)
    ThreadPoolTaskExecutor refreshExecutor(ApiSourceProperties properties) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(properties.refreshWorkers());
        executor.setMaxPoolSize(properties.refreshWorkers());
        executor.setQueueCapacity(properties.refreshWorkers() * 2);
        executor.setThreadNamePrefix("api-refresh-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(45);
        executor.initialize();
        return executor;
    }
}
