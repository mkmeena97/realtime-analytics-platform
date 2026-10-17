package com.analytics.alert.history;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface MetricPointRepository extends JpaRepository<MetricPoint, Long> {

    List<MetricPoint> findByRuleIdAndCheckedAtAfterOrderByCheckedAtDesc(UUID ruleId, Instant after, Limit limit);

    @Modifying
    @Query("DELETE FROM MetricPoint p WHERE p.checkedAt < :before")
    int deleteOlderThan(@Param("before") Instant before);
}
