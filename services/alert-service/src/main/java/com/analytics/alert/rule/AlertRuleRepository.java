package com.analytics.alert.rule;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AlertRuleRepository extends JpaRepository<AlertRule, UUID> {

    List<AlertRule> findAllByOwnerIdOrderByCreatedAtDesc(String ownerId);

    Optional<AlertRule> findByIdAndOwnerId(UUID id, String ownerId);

    List<AlertRule> findAllByDataSourceIdAndEnabledTrue(UUID dataSourceId);

    long countByOwnerId(String ownerId);

    /** Locks the rule while a check is recorded, so two checks at once cannot both notify. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM AlertRule r WHERE r.id = :id")
    Optional<AlertRule> lockById(@Param("id") UUID id);

    @Modifying
    @Query("DELETE FROM AlertRule r WHERE r.ownerId = :ownerId AND r.dataSourceId = :dataSourceId")
    int deleteAllForSource(@Param("ownerId") String ownerId, @Param("dataSourceId") UUID dataSourceId);
}
