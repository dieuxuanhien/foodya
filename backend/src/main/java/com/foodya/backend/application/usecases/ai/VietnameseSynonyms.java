package com.foodya.backend.application.usecases.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Vietnamese food vocabulary expansion, loaded from a resource file so the map can be edited
 * without a rebuild.
 *
 * <p>Expansion is deliberately restricted to the <strong>lexical</strong> query. Concatenating
 * synonyms into the vector query shifts the embedding away from what the customer actually
 * asked, which measurably hurts recall.
 */
public final class VietnameseSynonyms {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Map<String, List<String>> SYNONYMS = load();

    private VietnameseSynonyms() {
    }

    /**
     * Appends English/alternate terms for any known Vietnamese term present in the text.
     * Accent-insensitive: the input is expected to be accent-normalised by the caller.
     */
    public static String expand(String normalizedText) {
        if (normalizedText == null || normalizedText.isBlank()) {
            return "";
        }
        StringBuilder expanded = new StringBuilder(normalizedText);
        for (Map.Entry<String, List<String>> entry : SYNONYMS.entrySet()) {
            if (normalizedText.contains(entry.getKey())) {
                for (String synonym : entry.getValue()) {
                    expanded.append(' ').append(synonym);
                }
            }
        }
        return expanded.toString().trim();
    }

    private static Map<String, List<String>> load() {
        try (InputStream stream = VietnameseSynonyms.class.getResourceAsStream("/data/vi-food-synonyms.json")) {
            if (stream == null) {
                return Map.of();
            }
            JsonNode root = MAPPER.readTree(stream);
            Map<String, List<String>> map = new java.util.LinkedHashMap<>();
            Iterator<Map.Entry<String, JsonNode>> fields = root.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                List<String> values = new ArrayList<>();
                field.getValue().forEach(node -> values.add(node.asText()));
                map.put(field.getKey(), List.copyOf(values));
            }
            return Map.copyOf(map);
        } catch (Exception ex) {
            return Map.of();
        }
    }
}
