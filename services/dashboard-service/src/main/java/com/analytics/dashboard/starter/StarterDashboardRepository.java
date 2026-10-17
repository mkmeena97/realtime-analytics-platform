package com.analytics.dashboard.starter;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface StarterDashboardRepository extends JpaRepository<StarterDashboard, StarterDashboard.Key> {

    List<StarterDashboard> findAllByIdOwnerId(String ownerId);

    java.util.Optional<StarterDashboard> findByIdOwnerIdAndIdDataSourceId(String ownerId, UUID dataSourceId);

    /**
     * Claims a data source's overview: 1 if this call may create it, 0 if it was already claimed.
     * A concurrent claim waits for the first one and then gets 0, so an overview is created once.
     */
    @Modifying
    @Query(value = """
            INSERT INTO starter_dashboards (owner_id, data_source_id, dashboard_id, created_at)
            VALUES (:ownerId, :sourceId, NULL, now())
            ON CONFLICT (owner_id, data_source_id) DO NOTHING
            """, nativeQuery = true)
    int claim(@Param("ownerId") String ownerId, @Param("sourceId") UUID sourceId);

    @Modifying
    @Query(value = "UPDATE starter_dashboards SET dashboard_id = :dashboardId WHERE owner_id = :ownerId AND data_source_id = :sourceId",
            nativeQuery = true)
    int attach(@Param("ownerId") String ownerId, @Param("sourceId") UUID sourceId, @Param("dashboardId") UUID dashboardId);
}
