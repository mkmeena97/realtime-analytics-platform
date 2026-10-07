package com.analytics.datasource.api;

import com.analytics.datasource.config.ApiSourceConfig;
import com.analytics.datasource.source.DataSourceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;

/**
 * Every few seconds, claims the API sources that are due and refreshes them in a small pool.
 * Only as many are claimed as the pool can take, and claiming is safe with several instances.
 */
@Component
public class RefreshScheduler {

    private static final Logger log = LoggerFactory.getLogger(RefreshScheduler.class);

    private final DataSourceRepository repository;
    private final RefreshWorker worker;
    private final ThreadPoolTaskExecutor executor;
    private final TransactionTemplate tx;
    private final ApiSourceProperties properties;

    public RefreshScheduler(DataSourceRepository repository, RefreshWorker worker,
                            @Qualifier(ApiSourceConfig.REFRESH_EXECUTOR) ThreadPoolTaskExecutor executor,
                            TransactionTemplate tx, ApiSourceProperties properties) {
        this.repository = repository;
        this.worker = worker;
        this.executor = executor;
        this.tx = tx;
        this.properties = properties;
    }

    @Scheduled(initialDelayString = "PT10S", fixedDelayString = "PT5S")
    public void runDue() {
        if (!properties.schedulerEnabled()) {
            return;
        }
        int busy = executor.getActiveCount() + executor.getQueueSize();
        int free = properties.refreshWorkers() * 2 - busy;
        if (free <= 0) {
            return;
        }
        List<UUID> due = tx.execute(status ->
                repository.claimDueRefreshes(free, (int) properties.lease().toSeconds()));
        for (UUID id : due == null ? List.<UUID>of() : due) {
            try {
                executor.execute(() -> worker.refresh(id));
            } catch (TaskRejectedException e) {
                log.warn("Refresh pool full; API source {} will be retried when its lease expires", id);
            }
        }
    }
}
