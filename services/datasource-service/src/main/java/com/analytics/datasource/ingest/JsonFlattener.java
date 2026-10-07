package com.analytics.datasource.ingest;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.MappingIterator;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Turns a JSON upload into flat, newline-delimited JSON, one record per line.
 * Accepts an array of objects, newline-delimited objects, or a single object.
 * Nested objects become dotted column names ("address.city"); arrays are kept as JSON text.
 * Records are streamed one at a time, so large files never sit fully in memory.
 */
public final class JsonFlattener {

    private static final int MAX_NESTING = 5;
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private JsonFlattener() {
    }

    static long toNdjson(Path input, Path output, long maxRows) throws IOException {
        long rows = 0;
        try (InputStream in = Files.newInputStream(input);
             MappingIterator<JsonNode> records = MAPPER.readerFor(JsonNode.class).readValues(in);
             BufferedWriter out = Files.newBufferedWriter(output, StandardCharsets.UTF_8)) {
            while (records.hasNextValue()) {
                JsonNode record = records.nextValue();
                if (!record.isObject()) {
                    throw new IngestionException("Each JSON record must be an object, like {\"name\": \"value\"}.");
                }
                if (++rows > maxRows) {
                    throw new IngestionException("The file has more than " + maxRows + " records.");
                }
                ObjectNode flat = MAPPER.createObjectNode();
                flatten("", record, flat, 0);
                out.write(MAPPER.writeValueAsString(flat));
                out.newLine();
            }
        } catch (JacksonException e) {
            throw new IngestionException("The file is not valid JSON.", e);
        }
        if (rows == 0) {
            throw new IngestionException("The JSON file contains no records.");
        }
        return rows;
    }

    /** One record flattened the same way as during conversion (for previews). */
    public static ObjectNode flattenRecord(JsonNode record) {
        ObjectNode flat = MAPPER.createObjectNode();
        flatten("", record, flat, 0);
        return flat;
    }

    private static void flatten(String prefix, JsonNode node, ObjectNode out, int depth) {
        for (Map.Entry<String, JsonNode> field : node.properties()) {
            String key = prefix.isEmpty() ? field.getKey() : prefix + "." + field.getKey();
            JsonNode value = field.getValue();
            if (value.isObject() && depth < MAX_NESTING) {
                flatten(key, value, out, depth + 1);
            } else if (value.isObject() || value.isArray()) {
                out.put(key, value.toString());
            } else {
                out.set(key, value);
            }
        }
    }
}
