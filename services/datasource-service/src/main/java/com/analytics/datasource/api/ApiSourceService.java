package com.analytics.datasource.api;

import com.analytics.common.web.NotFoundException;
import com.analytics.datasource.ingest.IngestionException;
import com.analytics.datasource.source.DataSource;
import com.analytics.datasource.source.DataSourceRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.FileSystemUtils;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * Creating, testing and editing API sources. The data itself is fetched by the
 * {@link RefreshWorker}, on schedule and on request.
 */
@Service
public class ApiSourceService {

    static final int MAX_API_SOURCES_PER_USER = 100;
    private static final int PREVIEW_ROWS = 20;
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final DataSourceRepository repository;
    private final SecretBox secrets;
    private final ApiLoader loader;
    private final Path stagingRoot;

    public ApiSourceService(DataSourceRepository repository, SecretBox secrets, ApiLoader loader,
                            @Value("${app.storage.staging-dir}") String stagingDir) {
        this.repository = repository;
        this.secrets = secrets;
        this.loader = loader;
        this.stagingRoot = Path.of(stagingDir).toAbsolutePath().normalize();
    }

    /**
     * Calls the API once and shows what would be loaded, without saving anything. When editing an
     * existing source, an empty secret means "use the stored one".
     */
    public ApiPreview test(String ownerId, ApiConnectionRequest request, UUID existingId) throws IOException {
        ApiConfig config = ApiConfigValidator.toConfig(request);
        String secret = blankToNull(request.secret());
        if (secret == null && existingId != null && config.needsSecret()) {
            DataSource existing = owned(ownerId, existingId);
            if (existing.getApiSecret() != null) {
                secret = secrets.decrypt(existing.getApiSecret(), existing.getId());
            }
        }
        requireSecret(config, secret);

        Path workDir = Files.createDirectories(stagingRoot.resolve("api-test-" + UUID.randomUUID()));
        try {
            ApiLoader.Loaded loaded = loader.load(config, secret, null, null, true, PREVIEW_ROWS, workDir);
            return new ApiPreview(loaded.recordsPath(), loaded.result().rowCount(),
                    loaded.result().columns().stream().map(c -> new ApiPreview.Column(c.getName(), c.getDataType())).toList(),
                    loaded.preview());
        } finally {
            FileSystemUtils.deleteRecursively(workDir);
        }
    }

    /** Saves a new API source as PENDING; its first fetch runs within seconds. */
    @Transactional
    public DataSource create(String ownerId, ApiConnectionRequest request) {
        String name = requireName(request.name());
        ApiConfig config = ApiConfigValidator.toConfig(request);
        int interval = ApiConfigValidator.interval(request.refreshIntervalSeconds());
        String secret = blankToNull(request.secret());
        requireSecret(config, secret);
        if (repository.countByOwnerIdAndType(ownerId, DataSource.Type.API) >= MAX_API_SOURCES_PER_USER) {
            throw new IngestionException("You can connect at most " + MAX_API_SOURCES_PER_USER + " APIs. Delete one first.");
        }

        DataSource source = DataSource.apiSource(ownerId, name, MAPPER.writeValueAsString(config), interval);
        if (config.needsSecret()) {
            source.setApiSecret(secrets.encrypt(secret, source.getId()));
        }
        return repository.save(source);
    }

    /** Changes the connection. An empty secret keeps the stored one. The data is fetched again right away. */
    @Transactional
    public DataSource update(String ownerId, UUID id, ApiConnectionRequest request) {
        DataSource source = ownedApi(ownerId, id);
        String name = requireName(request.name());
        ApiConfig config = ApiConfigValidator.toConfig(request);
        int interval = ApiConfigValidator.interval(request.refreshIntervalSeconds());
        String secret = blankToNull(request.secret());

        if (!config.needsSecret()) {
            source.setApiSecret(null);
        } else if (secret != null) {
            source.setApiSecret(secrets.encrypt(secret, source.getId()));
        } else if (source.getApiSecret() == null) {
            requireSecret(config, null);
        }
        source.updateApiConnection(name, MAPPER.writeValueAsString(config), interval);
        return source;
    }

    @Transactional(readOnly = true)
    public ApiConnectionResponse connection(String ownerId, UUID id) {
        DataSource source = ownedApi(ownerId, id);
        ApiConfig c = MAPPER.readValue(source.getApiConfig(), ApiConfig.class);
        return new ApiConnectionResponse(source.getName(), c.url(), c.method(), c.headers(), c.body(), c.recordsPath(),
                c.authType(), c.authName(), c.username(), source.getApiSecret() != null,
                source.getRefreshIntervalSeconds());
    }

    /** Asks for a fetch as soon as possible (within a few seconds). */
    @Transactional
    public DataSource requestRefresh(String ownerId, UUID id) {
        DataSource source = ownedApi(ownerId, id);
        source.requestRefresh();
        return source;
    }

    private DataSource owned(String ownerId, UUID id) {
        return repository.findByIdAndOwnerId(id, ownerId)
                .orElseThrow(() -> new NotFoundException("Data source not found."));
    }

    private DataSource ownedApi(String ownerId, UUID id) {
        DataSource source = owned(ownerId, id);
        if (source.getType() != DataSource.Type.API) {
            throw new IngestionException("This data source is an uploaded file, not an API connection.");
        }
        return source;
    }

    private static String requireName(String name) {
        if (name == null || name.isBlank()) {
            throw new IngestionException("Give the data source a name.");
        }
        return name.strip();
    }

    private static void requireSecret(ApiConfig config, String secret) {
        if (config.needsSecret() && secret == null) {
            throw new IngestionException(switch (config.authType()) {
                case BEARER -> "Enter the access token.";
                case BASIC -> "Enter the password.";
                default -> "Enter the API key.";
            });
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
