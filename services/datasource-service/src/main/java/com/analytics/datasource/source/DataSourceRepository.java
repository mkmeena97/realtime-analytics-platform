package com.analytics.datasource.source;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DataSourceRepository extends JpaRepository<DataSource, UUID> {

    List<DataSource> findAllByOwnerIdOrderByCreatedAtDesc(String ownerId);

    Optional<DataSource> findByIdAndOwnerId(UUID id, String ownerId);

    List<DataSource> findAllByStatusAndUpdatedAtBefore(DataSource.Status status, Instant before);
}
