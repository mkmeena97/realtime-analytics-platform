package com.analytics.dashboard.share;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DashboardShareRepository extends JpaRepository<DashboardShare, DashboardShare.Key> {

    List<DashboardShare> findAllByIdDashboardIdOrderByCreatedAt(UUID dashboardId);

    List<DashboardShare> findAllByIdRecipientId(String recipientId);

    Optional<DashboardShare> findByIdDashboardIdAndIdRecipientId(UUID dashboardId, String recipientId);

    long countByIdDashboardId(UUID dashboardId);

    /** Users a source's data is shared with through a dashboard (for live updates). */
    @Query(value = """
            SELECT DISTINCT s.recipient_id FROM dashboard_shares s
            JOIN dashboard_widgets w ON w.dashboard_id = s.dashboard_id
            JOIN charts c ON c.id = w.chart_id
            WHERE c.data_source_id = :sourceId
            """, nativeQuery = true)
    List<String> findViewersOfSource(@Param("sourceId") UUID sourceId);
}
