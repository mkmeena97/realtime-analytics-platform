package com.analytics.datasource.api;

import com.analytics.datasource.ingest.IngestionException;
import com.analytics.datasource.ingest.JsonFlattener;
import com.analytics.datasource.ingest.ParquetConverter;
import com.analytics.datasource.source.DataSource.FileFormat;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Fetches an API and turns its records into Parquet: call the API, find the records, skip the work
 * if they are the same as last time, otherwise convert them exactly like an uploaded JSON file.
 */
public class ApiLoader {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final ApiFetcher fetcher;
    private final ParquetConverter converter;

    public ApiLoader(ApiFetcher fetcher, ParquetConverter converter) {
        this.fetcher = fetcher;
        this.converter = converter;
    }

    /**
     * @param unchanged      true when the data is the same as last time; then nothing was converted
     * @param result         columns and row count of the new data (null when unchanged)
     * @param parquet        the converted file inside the work folder (null when unchanged)
     * @param recordsPath    the records path that was used (may be a suggestion, see {@link #load})
     * @param preview        the first records, flattened like the stored columns
     */
    public record Loaded(boolean unchanged, ParquetConverter.Result result, Path parquet, String hash, String etag,
                         String recordsPath, List<JsonNode> preview) {
    }

    /**
     * @param knownEtag    ETag of the last fetch; the API may answer "not modified"
     * @param knownHash    fingerprint of the last stored records; equal records are not converted again
     * @param suggestPath  with an empty records path, look for the records automatically (connection test)
     * @param previewRows  how many records to return for a preview (0 for none)
     * @param workDir      private, empty folder; the caller deletes it afterwards
     */
    public Loaded load(ApiConfig config, String secret, String knownEtag, String knownHash, boolean suggestPath,
                       int previewRows, Path workDir) throws IOException {
        ApiFetcher.Fetched fetched = fetcher.fetch(config, secret, knownEtag, workDir.resolve("response.json"));
        if (fetched.notModified()) {
            return new Loaded(true, null, null, knownHash, fetched.etag(), config.recordsPath(), List.of());
        }

        JsonNode root;
        try {
            root = MAPPER.readTree(fetched.bodyFile().toFile());
        } catch (JacksonException e) {
            throw new IngestionException("The API did not return valid JSON.");
        }
        if (root == null || root.isMissingNode()) {
            throw new IngestionException("The API returned an empty answer.");
        }
        Files.deleteIfExists(fetched.bodyFile());

        String path = config.recordsPath();
        if (path.isEmpty() && suggestPath) {
            String suggestion = RecordsLocator.suggest(root);
            if (suggestion != null) {
                path = suggestion;
            }
        }
        JsonNode located = RecordsLocator.locate(root, path);
        ArrayNode records;
        if (located.isArray()) {
            records = (ArrayNode) located;
        } else if (located.isObject()) {
            records = MAPPER.createArrayNode().add(located);
        } else {
            throw new IngestionException("The records path must point to a list of records or a single record.");
        }
        if (records.isEmpty()) {
            throw new IngestionException("The API returned no records" + (path.isEmpty() ? "." : " at \"" + path + "\"."));
        }

        byte[] bytes = MAPPER.writeValueAsBytes(records);
        String hash = sha256(bytes);
        List<JsonNode> preview = new ArrayList<>();
        for (int i = 0; i < Math.min(previewRows, records.size()); i++) {
            if (records.get(i).isObject()) {
                preview.add(JsonFlattener.flattenRecord(records.get(i)));
            }
        }
        if (hash.equals(knownHash)) {
            return new Loaded(true, null, null, hash, fetched.etag(), path, preview);
        }

        Path recordsFile = workDir.resolve("records.json");
        Files.write(recordsFile, bytes);
        Path parquet = workDir.resolve("data.parquet");
        ParquetConverter.Result result = converter.convert(recordsFile, FileFormat.JSON, null, workDir, parquet);
        return new Loaded(false, result, parquet, hash, fetched.etag(), path, preview);
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
