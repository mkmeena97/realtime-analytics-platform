package com.analytics.datasource.hook;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface PushBatchRepository extends JpaRepository<PushBatch, Long> {

    List<PushBatch> findBySourceIdOrderByIdAsc(UUID sourceId, Limit limit);

    long countBySourceId(UUID sourceId);

    @Query(value = "SELECT DISTINCT source_id FROM push_batches LIMIT :limit", nativeQuery = true)
    List<UUID> sourcesWithBatches(@Param("limit") int limit);

    /**
     * Takes the per-source lock for the current transaction, or answers false when another instance
     * holds it (then that instance is already applying this source's deliveries).
     */
    @Query(value = "SELECT pg_try_advisory_xact_lock(hashtext('push:' || CAST(:sourceId AS text)))", nativeQuery = true)
    boolean tryLock(@Param("sourceId") UUID sourceId);
}
