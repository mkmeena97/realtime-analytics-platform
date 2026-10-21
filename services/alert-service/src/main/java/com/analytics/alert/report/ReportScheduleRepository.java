package com.analytics.alert.report;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReportScheduleRepository extends JpaRepository<ReportSchedule, UUID> {

    List<ReportSchedule> findByOwnerIdOrderByCreatedAtDesc(String ownerId);

    Optional<ReportSchedule> findByIdAndOwnerId(UUID id, String ownerId);

    long countByOwnerId(String ownerId);

    /** Reports due now that no other sender holds; rows another instance has locked are skipped. */
    @Query(value = """
            SELECT * FROM report_schedules
            WHERE enabled AND next_run_at <= :now AND (lease_until IS NULL OR lease_until < :now)
            ORDER BY next_run_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<ReportSchedule> lockDue(@Param("now") Instant now, @Param("limit") int limit);
}
