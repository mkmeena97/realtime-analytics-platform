package com.analytics.datasource.hook;

import com.analytics.common.web.NotFoundException;
import com.analytics.datasource.source.DataSource;
import com.analytics.datasource.source.DataSourceRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * Webhooks. A PUSH source receives records: each delivery is checked, stamped with the time it
 * arrived, and queued; {@link PushApplier} adds queued deliveries to the data a moment later. An
 * API source can have a webhook too: a delivery then just asks for a refresh right away.
 */
@Service
public class WebhookService {

    public static final int MAX_PUSH_SOURCES_PER_USER = 50;
    /** Added to every delivered record (unless it already has one), so data can be charted over time. */
    public static final String RECEIVED_AT = "received_at";
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final DataSourceRepository sources;
    private final PushBatchRepository batches;
    private final WebhookProperties limits;

    public WebhookService(DataSourceRepository sources, PushBatchRepository batches, WebhookProperties limits) {
        this.sources = sources;
        this.batches = batches;
        this.limits = limits;
    }

    /** A source and the token for its webhook; the token is shown once and never stored in plain text. */
    public record WithToken(DataSource source, String token) {
    }

    // ---------- Managed by the owner ----------

    @Transactional
    public WithToken createPushSource(String ownerId, String name, DataSource.PushMode mode) {
        if (sources.countByOwnerIdAndType(ownerId, DataSource.Type.PUSH) >= MAX_PUSH_SOURCES_PER_USER) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "You can have up to " + MAX_PUSH_SOURCES_PER_USER + " webhook sources.");
        }
        DataSource source = DataSource.pushSource(ownerId, name.strip(), mode);
        String token = HookTokens.generate();
        source.setHookToken(HookTokens.hash(token), HookTokens.hint(token));
        return new WithToken(sources.save(source), token);
    }

    /** A new token; the old one stops working at once. Works for PUSH and API sources. */
    @Transactional
    public WithToken newToken(String ownerId, UUID id) {
        DataSource source = owned(ownerId, id);
        if (source.getType() == DataSource.Type.FILE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Uploaded files cannot have a webhook.");
        }
        String token = HookTokens.generate();
        source.setHookToken(HookTokens.hash(token), HookTokens.hint(token));
        return new WithToken(source, token);
    }

    /** Turns an API source's webhook off. A PUSH source always keeps one (it is how its data arrives). */
    @Transactional
    public DataSource removeToken(String ownerId, UUID id) {
        DataSource source = owned(ownerId, id);
        if (source.getType() == DataSource.Type.PUSH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A webhook source needs its webhook. Create a new token instead, or delete the source.");
        }
        source.setHookToken(null, null);
        return source;
    }

    // ---------- Called by other systems ----------

    /** What a delivery did: records queued, or a refresh requested. */
    public record Receipt(int accepted, boolean refreshRequested) {
    }

    @Transactional
    public Receipt receive(UUID id, String token, InputStream body) throws IOException {
        DataSource source = sources.findById(id).orElse(null);
        if (source == null || !HookTokens.matches(token, source.getHookTokenHash())) {
            throw unknown(); // the same answer for unknown sources and wrong tokens
        }
        if (source.getType() == DataSource.Type.API) {
            source.requestRefresh();
            return new Receipt(0, true);
        }
        if (source.getType() != DataSource.Type.PUSH) {
            throw unknown();
        }
        if (batches.countBySourceId(id) >= limits.maxPending()) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many deliveries are waiting to be added. Send fewer, larger deliveries, or try again shortly.");
        }
        Instant now = Instant.now();
        ArrayNode records = records(read(body), now);
        batches.save(new PushBatch(id, now, records.size(), JSON.writeValueAsString(records)));
        return new Receipt(records.size(), false);
    }

    private byte[] read(InputStream body) throws IOException {
        byte[] bytes = body.readNBytes((int) Math.min(Integer.MAX_VALUE - 8, limits.maxBytes() + 1));
        if (bytes.length > limits.maxBytes()) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE,
                    "A delivery can be at most " + (limits.maxBytes() / (1024 * 1024)) + " MB. Split it into several.");
        }
        if (bytes.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The delivery is empty. Send JSON records.");
        }
        return bytes;
    }

    /**
     * The records of a delivery: a JSON object, an array of objects, or an object with the records
     * under "records" or "data". Each record gets {@value #RECEIVED_AT} unless it has one.
     */
    ArrayNode records(byte[] body, Instant now) {
        JsonNode root;
        try {
            root = JSON.readTree(body);
        } catch (JacksonException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The delivery is not valid JSON.");
        }
        JsonNode list = root;
        if (root.isObject() && root.path("records").isArray()) {
            list = root.path("records");
        } else if (root.isObject() && root.path("data").isArray()) {
            list = root.path("data");
        }
        ArrayNode records = JSON.createArrayNode();
        if (list.isObject()) {
            records.add(list);
        } else if (list.isArray()) {
            for (JsonNode record : list) {
                if (!record.isObject()) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Every record must be a JSON object, like {\"name\": \"value\"}.");
                }
                records.add(record);
            }
        } else {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Send a JSON object, a list of objects, or {\"records\": [...]}.");
        }
        if (records.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The delivery has no records.");
        }
        if (records.size() > limits.maxRecords()) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE,
                    "A delivery can have at most " + limits.maxRecords() + " records. Split it into several.");
        }
        String stamp = TIMESTAMP.format(now);
        for (JsonNode record : records) {
            if (!record.has(RECEIVED_AT)) {
                ((ObjectNode) record).put(RECEIVED_AT, stamp);
            }
        }
        return records;
    }

    private static ResponseStatusException unknown() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unknown webhook or wrong token.");
    }

    private DataSource owned(String ownerId, UUID id) {
        return sources.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> new NotFoundException("Data source not found."));
    }
}
