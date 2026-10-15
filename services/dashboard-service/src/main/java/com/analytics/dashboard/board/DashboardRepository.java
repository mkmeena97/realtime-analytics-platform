package com.analytics.dashboard.board;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DashboardRepository extends JpaRepository<Dashboard, UUID> {

    /** Widgets are loaded in the same query, so listing dashboards is one round trip. */
    @EntityGraph(attributePaths = "widgets")
    List<Dashboard> findAllByOwnerIdOrderByUpdatedAtDesc(String ownerId);

    Optional<Dashboard> findByIdAndOwnerId(UUID id, String ownerId);

    @EntityGraph(attributePaths = "widgets")
    Optional<Dashboard> findWithWidgetsById(UUID id);

    long countByOwnerId(String ownerId);
}
