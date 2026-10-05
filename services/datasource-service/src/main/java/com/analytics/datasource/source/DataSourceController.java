package com.analytics.datasource.source;

import com.analytics.common.security.CurrentUser;
import com.analytics.common.web.NotFoundException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Read access to data sources. Users only ever see their own; a source owned by someone else
 * answers 404, exactly like one that does not exist.
 * Upload and API registration endpoints are added in the next roadmap step.
 */
@RestController
@RequestMapping("/datasources")
@Transactional(readOnly = true)
public class DataSourceController {

    private final DataSourceRepository repository;

    public DataSourceController(DataSourceRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public List<DataSourceResponse> list(@AuthenticationPrincipal Jwt jwt) {
        CurrentUser user = CurrentUser.from(jwt);
        return repository.findAllByOwnerIdOrderByCreatedAtDesc(user.id()).stream()
                .map(DataSourceResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    public DataSourceResponse get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        CurrentUser user = CurrentUser.from(jwt);
        return repository.findByIdAndOwnerId(id, user.id())
                .map(DataSourceResponse::from)
                .orElseThrow(() -> new NotFoundException("Data source not found."));
    }

    public record DataSourceResponse(UUID id, String name, DataSource.Type type, DataSource.Status status,
                                     Instant createdAt, Instant updatedAt) {
        static DataSourceResponse from(DataSource source) {
            return new DataSourceResponse(source.getId(), source.getName(), source.getType(), source.getStatus(),
                    source.getCreatedAt(), source.getUpdatedAt());
        }
    }
}
