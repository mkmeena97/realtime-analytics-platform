package com.analytics.dashboard.chart;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChartRepository extends JpaRepository<Chart, UUID> {

    List<Chart> findAllByOwnerIdOrderByUpdatedAtDesc(String ownerId);

    List<Chart> findAllByOwnerIdAndDataSourceIdOrderByUpdatedAtDesc(String ownerId, UUID dataSourceId);

    Optional<Chart> findByIdAndOwnerId(UUID id, String ownerId);

    long countByOwnerId(String ownerId);

    List<Chart> findAllByOwnerIdAndIdIn(String ownerId, java.util.Collection<UUID> ids);

    @Modifying
    @Query("DELETE FROM Chart c WHERE c.ownerId = :ownerId AND c.dataSourceId = :dataSourceId")
    int deleteAllForSource(@Param("ownerId") String ownerId, @Param("dataSourceId") UUID dataSourceId);
}
