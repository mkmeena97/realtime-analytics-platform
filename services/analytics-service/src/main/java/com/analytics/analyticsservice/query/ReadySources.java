package com.analytics.analyticsservice.query;

import com.analytics.analyticsservice.config.AnalyticsProperties;
import com.analytics.common.datasource.DataSourceClient;
import com.analytics.common.datasource.SourceInfo;
import com.analytics.common.security.CurrentUser;
import com.analytics.common.storage.StorageLayout;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * Finds a data source the signed-in user may query and the Parquet file holding its data,
 * or explains why it cannot be queried yet.
 */
@Component
public class ReadySources {

    private final DataSourceClient sources;
    private final Path storageDir;

    public ReadySources(DataSourceClient sources, AnalyticsProperties properties) {
        this.sources = sources;
        this.storageDir = Path.of(properties.storage().baseDir());
    }

    public record ReadySource(SourceInfo info, Path parquet) {
    }

    public ReadySource resolve(UUID id, Jwt jwt) {
        SourceInfo source = sources.get(id, jwt.getTokenValue());
        if (!source.isReady()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "FAILED".equals(source.status())
                    ? "This data source failed to process, so it has no data to show."
                    : "This data source is still being processed. Try again in a moment.");
        }
        Path parquet = StorageLayout.dataFile(storageDir, CurrentUser.from(jwt).id(), id);
        if (!Files.isRegularFile(parquet)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "The data for this source is missing. Delete it and upload the file again.");
        }
        return new ReadySource(source, parquet);
    }
}
