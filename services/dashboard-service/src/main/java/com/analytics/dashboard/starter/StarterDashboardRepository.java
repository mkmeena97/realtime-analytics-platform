package com.analytics.dashboard.starter;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface StarterDashboardRepository extends JpaRepository<StarterDashboard, StarterDashboard.Key> {

    List<StarterDashboard> findAllByIdOwnerId(String ownerId);

    java.util.Optional<StarterDashboard> findByIdOwnerIdAndIdDataSourceId(String ownerId, UUID dataSourceId);
}
