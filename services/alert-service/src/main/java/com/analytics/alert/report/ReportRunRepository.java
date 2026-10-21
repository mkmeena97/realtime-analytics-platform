package com.analytics.alert.report;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ReportRunRepository extends JpaRepository<ReportRun, UUID> {

    List<ReportRun> findByScheduleIdOrderByStartedAtDesc(UUID scheduleId, Limit limit);

    @Modifying
    @Query("DELETE FROM ReportRun r WHERE r.startedAt < :before")
    int deleteOlderThan(@Param("before") Instant before);
}
