package com.analytics.datasource.api;

import com.analytics.datasource.ingest.IngestionException;
import tools.jackson.databind.JsonNode;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Finds the list of records inside an API response. Most APIs wrap their data, e.g.
 * {"data": {"items": [...]}}; the records path "data.items" points at the list. Numbers select an
 * element of an array ("results.0.rows").
 */
final class RecordsLocator {

    static final Pattern PATH = Pattern.compile("^$|^[\\w$@-]+(\\.[\\w$@-]+){0,9}$");
    private static final int SEARCH_DEPTH = 4;

    private RecordsLocator() {
    }

    /** The node at {@code path}, or the response itself for an empty path. */
    static JsonNode locate(JsonNode root, String path) {
        if (path.isEmpty()) {
            return root;
        }
        JsonNode node = root;
        for (String segment : path.split("\\.")) {
            JsonNode next = null;
            if (node.isObject()) {
                next = node.get(segment);
            } else if (node.isArray() && segment.chars().allMatch(Character::isDigit) && segment.length() < 9) {
                next = node.get(Integer.parseInt(segment));
            }
            if (next == null || next.isNull()) {
                String hint = suggest(root);
                throw new IngestionException("Nothing was found at the records path \"" + path + "\"."
                        + (hint == null ? "" : " Try \"" + hint + "\"."));
            }
            node = next;
        }
        return node;
    }

    /**
     * Suggests where the records are: the largest list of objects within a few levels of the root.
     * Returns "" when the response itself is a list, or null when no list of objects is found.
     */
    static String suggest(JsonNode root) {
        if (root.isArray()) {
            return "";
        }
        record Item(String path, JsonNode node, int depth) {
        }
        Deque<Item> queue = new ArrayDeque<>();
        queue.add(new Item("", root, 0));
        String best = null;
        int bestSize = 0;
        while (!queue.isEmpty()) {
            Item item = queue.poll();
            if (!item.node().isObject() || item.depth() >= SEARCH_DEPTH) {
                continue;
            }
            for (Map.Entry<String, JsonNode> field : item.node().properties()) {
                if (!PATH.matcher(field.getKey()).matches() || field.getKey().contains(".")) {
                    continue;
                }
                String path = item.path().isEmpty() ? field.getKey() : item.path() + "." + field.getKey();
                JsonNode value = field.getValue();
                if (value.isArray() && !value.isEmpty() && value.get(0).isObject() && value.size() > bestSize) {
                    best = path;
                    bestSize = value.size();
                } else if (value.isObject()) {
                    queue.add(new Item(path, value, item.depth() + 1));
                }
            }
        }
        return best;
    }
}
