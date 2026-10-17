package com.analytics.alert.history;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AlertEventRepository extends JpaRepository<AlertEvent, UUID> {

    List<AlertEvent> findByOwnerIdOrderByTriggeredAtDesc(String ownerId, Limit limit);

    List<AlertEvent> findByOwnerIdAndRuleIdOrderByTriggeredAtDesc(String ownerId, UUID ruleId, Limit limit);

    long countByOwnerIdAndReadAtIsNull(String ownerId);

    @Modifying
    @Query("UPDATE AlertEvent e SET e.readAt = :now WHERE e.ownerId = :ownerId AND e.readAt IS NULL")
    int markAllRead(@Param("ownerId") String ownerId, @Param("now") Instant now);

    /** Emails that are due; locked so several instances never send the same one. */
    @Query(value = """
            SELECT * FROM alert_events
            WHERE email_status = 'PENDING' AND email_next_attempt_at <= :now
            ORDER BY email_next_attempt_at LIMIT :limit FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<AlertEvent> lockDueEmails(@Param("now") Instant now, @Param("limit") int limit);

    @Modifying
    @Query("DELETE FROM AlertEvent e WHERE e.triggeredAt < :before")
    int deleteOlderThan(@Param("before") Instant before);
}
