package com.analytics.analyticsservice.query;

import com.analytics.analyticsservice.config.AnalyticsProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runs queries on a short-lived, sandboxed DuckDB instance: it can read only the storage folder,
 * has no network or extension downloads, capped memory and threads, frozen settings, and every
 * statement is cancelled when the time limit is reached.
 */
@Component
public class QueryEngine {

    private static final Logger log = LoggerFactory.getLogger(QueryEngine.class);

    private final AnalyticsProperties.Query limits;
    private final Path storageDir;
    private final ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "query-watchdog");
        thread.setDaemon(true);
        return thread;
    });

    public QueryEngine(AnalyticsProperties properties) {
        this.limits = properties.query();
        this.storageDir = Path.of(properties.storage().baseDir()).toAbsolutePath().normalize();
    }

    public record Page(long totalRows, List<List<Object>> rows) {
    }

    /** Runs the count and the data statement of a prepared query on one sandboxed connection. */
    public Page run(PreparedQuery query) {
        try (Connection connection = DriverManager.getConnection("jdbc:duckdb:")) {
            configure(connection);
            long total;
            try (PreparedStatement count = connection.prepareStatement(query.countSql())) {
                bind(count, query.countParams());
                try (ResultSet rs = withTimeout(count)) {
                    rs.next();
                    total = rs.getLong(1);
                }
            }
            List<List<Object>> rows = new ArrayList<>();
            try (PreparedStatement data = connection.prepareStatement(query.dataSql())) {
                bind(data, query.dataParams());
                try (ResultSet rs = withTimeout(data)) {
                    while (rs.next()) {
                        List<Object> row = new ArrayList<>(query.width());
                        for (int i = 1; i <= query.width(); i++) {
                            row.add(jsonValue(rs.getObject(i)));
                        }
                        rows.add(row);
                    }
                }
            }
            return new Page(total, rows);
        } catch (QueryTimeoutException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The query took too long. Add a filter or search to narrow it down.");
        } catch (SQLException e) {
            log.warn("Query failed: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "The data could not be read.");
        }
    }

    /** Receives the rows of a download one at a time, as JDBC values (dates stay dates). */
    @FunctionalInterface
    public interface RowSink {
        void row(Object[] values) throws java.io.IOException;
    }

    /**
     * Runs only the data statement of a query (no count) and passes each row to {@code sink}, with
     * the longer download time limit.
     *
     * @return how many rows were passed on
     */
    public long export(PreparedQuery query, RowSink sink) {
        try (Connection connection = DriverManager.getConnection("jdbc:duckdb:")) {
            configure(connection);
            try (PreparedStatement data = connection.prepareStatement(query.dataSql())) {
                bind(data, query.dataParams());
                try (ResultSet rs = withTimeout(data, limits.exportTimeout().toMillis())) {
                    long count = 0;
                    while (rs.next()) {
                        Object[] row = new Object[query.width()];
                        for (int i = 1; i <= query.width(); i++) {
                            row[i - 1] = exportValue(rs.getObject(i));
                        }
                        sink.row(row);
                        count++;
                    }
                    return count;
                }
            }
        } catch (QueryTimeoutException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The download took too long. Add a filter or search to make it smaller.");
        } catch (SQLException e) {
            if (e.getMessage() != null && e.getMessage().contains("INTERRUPT")) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "The download took too long. Add a filter or search to make it smaller.");
            }
            log.warn("Export query failed: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "The data could not be read.");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** Like {@link #jsonValue} but keeps dates and times as Java dates, for spreadsheets. */
    static Object exportValue(Object value) {
        return switch (value) {
            case null -> null;
            case Timestamp t -> t.toLocalDateTime();
            case java.sql.Date d -> d.toLocalDate();
            case LocalDateTime t -> t;
            case LocalDate d -> d;
            case OffsetDateTime t -> t.toLocalDateTime();
            default -> jsonValue(value);
        };
    }

    private void configure(Connection connection) throws SQLException {
        try (Statement sql = connection.createStatement()) {
            sql.execute("SET autoinstall_known_extensions = false");
            sql.execute("SET autoload_known_extensions = false");
            sql.execute("SET memory_limit = '" + limits.duckdbMemoryLimit().replace("'", "") + "'");
            sql.execute("SET threads = " + Math.max(1, limits.duckdbThreads()));
            String dir = storageDir.toString().replace('\\', '/');
            sql.execute("SET allowed_directories = ['" + (dir.endsWith("/") ? dir : dir + "/").replace("'", "''") + "']");
            sql.execute("SET enable_external_access = false");
            sql.execute("SET lock_configuration = true");
        }
    }

    private static void bind(PreparedStatement statement, List<Object> params) throws SQLException {
        for (int i = 0; i < params.size(); i++) {
            statement.setObject(i + 1, params.get(i));
        }
    }

    /** Executes the statement, cancelling it if it runs longer than the configured limit. */
    private ResultSet withTimeout(PreparedStatement statement) throws SQLException {
        return withTimeout(statement, limits.timeout().toMillis());
    }

    private ResultSet withTimeout(PreparedStatement statement, long millis) throws SQLException {
        AtomicBoolean timedOut = new AtomicBoolean(false);
        ScheduledFuture<?> cancel = watchdog.schedule(() -> {
            timedOut.set(true);
            try {
                statement.cancel();
            } catch (SQLException e) {
                log.warn("Could not cancel a slow query", e);
            }
        }, millis, TimeUnit.MILLISECONDS);
        try {
            return statement.executeQuery();
        } catch (SQLException e) {
            if (timedOut.get()) {
                throw new QueryTimeoutException();
            }
            throw e;
        } finally {
            cancel.cancel(false);
        }
    }

    /** Values the browser can show as is: numbers, booleans, text, and ISO dates and times. */
    static Object jsonValue(Object value) {
        return switch (value) {
            case null -> null;
            case Double d -> (d.isNaN() || d.isInfinite()) ? null : d;
            case Float f -> (f.isNaN() || f.isInfinite()) ? null : f.doubleValue();
            case java.math.BigInteger b -> b.bitLength() < 63 ? (Object) b.longValue() : new BigDecimal(b);
            case Number n when n instanceof Long || n instanceof Integer || n instanceof Short
                    || n instanceof Byte || n instanceof BigDecimal -> n;
            case Number n -> n.toString();
            case Boolean b -> b;
            case Timestamp t -> t.toLocalDateTime().toString().replace('T', ' ');
            case java.sql.Date d -> d.toLocalDate().toString();
            case LocalDateTime t -> t.toString().replace('T', ' ');
            case LocalDate d -> d.toString();
            case OffsetDateTime t -> t.toLocalDateTime().toString().replace('T', ' ');
            default -> value.toString();
        };
    }

    private static final class QueryTimeoutException extends RuntimeException {
    }
}
