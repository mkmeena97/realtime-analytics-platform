package com.analytics.datasource.config;

import com.analytics.datasource.ingest.IngestionProperties;
import com.analytics.datasource.ingest.ParquetConverter;
import com.analytics.datasource.outbox.EventPublisher;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableAsync
@EnableScheduling
@EnableConfigurationProperties(IngestionProperties.class)
public class IngestionConfig {

    public static final String INGESTION_EXECUTOR = "ingestionExecutor";

    /**
     * Conversions run in a small, bounded pool so a burst of uploads queues instead of exhausting
     * memory. When the queue is full, new uploads are refused with "try again shortly".
     */
    @Bean(name = INGESTION_EXECUTOR)
    TaskExecutor ingestionExecutor(@Value("${app.ingest.workers:2}") int workers,
                                   @Value("${app.ingest.queue-capacity:50}") int queueCapacity) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(workers);
        executor.setMaxPoolSize(workers);
        executor.setQueueCapacity(queueCapacity);
        executor.setThreadNamePrefix("ingest-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(60);
        executor.initialize();
        return executor;
    }

    @Bean
    ParquetConverter parquetConverter(IngestionProperties properties) {
        return new ParquetConverter(properties);
    }

    @Bean
    NewTopic dataSourceEventsTopic(@Value("${app.kafka.partitions:3}") int partitions,
                                   @Value("${app.kafka.replicas:1}") int replicas) {
        return TopicBuilder.name(EventPublisher.TOPIC).partitions(partitions).replicas(replicas).build();
    }
}
