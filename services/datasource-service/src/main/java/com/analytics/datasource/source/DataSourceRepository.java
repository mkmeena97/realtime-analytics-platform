package com.analytics.datasource.source;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DataSourceRepository extends JpaRepository<DataSource, UUID> {

    List<DataSource> findAllByOwnerIdOrderByCreatedAtDesc(String ownerId);

    Optional<DataSource> findByIdAndOwnerId(UUID id, String ownerId);

    long countByOwnerIdAndType(String ownerId, DataSource.Type type);

    List<DataSource> findAllByTypeAndStatusAndUpdatedAtBefore(DataSource.Type type, DataSource.Status status, Instant before);

    /**
     * Claims API sources that are due for a refresh. Rows locked by another instance are skipped, and
     * claimed rows get a lease (their next refresh moves into the future), so each refresh runs on
     * one instance only. If that instance dies, the lease expires and another one picks it up.
     * (Runs as a query because of RETURNING; it must run in a read-write transaction.)
     */
    @Transactional
    @Query(value = """
            UPDATE data_sources SET next_refresh_at = now() + make_interval(secs => :leaseSeconds)
            WHERE id IN (SELECT id FROM data_sources
                         WHERE type = 'API' AND next_refresh_at <= now()
                         ORDER BY next_refresh_at
                         LIMIT :limit
                         FOR UPDATE SKIP LOCKED)
            RETURNING id
            """, nativeQuery = true)
    List<UUID> claimDueRefreshes(@Param("limit") int limit, @Param("leaseSeconds") int leaseSeconds);
}
