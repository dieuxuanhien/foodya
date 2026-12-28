package com.foodya.backend.evaluation.rag;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * The hand-written Vietnamese RAG golden set. Each query carries a diacritic-stripped twin; both
 * variants are measured.
 */
public record GoldenSet(
        int schemaVersion,
        String description,
        Map<String, Integer> coverage,
        List<GoldenQuery> queries) {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public GoldenSet {
        coverage = coverage == null ? Map.of() : Map.copyOf(coverage);
        queries = queries == null ? List.of() : List.copyOf(queries);
    }

    public static GoldenSet load(Path path) throws IOException {
        return OBJECT_MAPPER.readValue(path.toFile(), GoldenSet.class);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GoldenQuery(
            String id,
            String category,
            String query,
            @JsonProperty("query_plain") String queryPlain,
            @JsonProperty("expect_item_names") List<String> expectItemNames,
            @JsonProperty("forbid_item_names") List<String> forbidItemNames,
            @JsonProperty("expected_intent") Map<String, Object> expectedIntent,
            @JsonProperty("conversation_context") String conversationContext) {

        public GoldenQuery {
            expectItemNames = expectItemNames == null ? List.of() : List.copyOf(expectItemNames);
            forbidItemNames = forbidItemNames == null ? List.of() : List.copyOf(forbidItemNames);
            expectedIntent = expectedIntent == null ? Map.of() : Map.copyOf(expectedIntent);
        }

        /** Adversarial queries with no expected items are excluded from recall/MRR. */
        public boolean scoredForRecall() {
            return !expectItemNames.isEmpty();
        }
    }

    /** Total retrieval variants: every query twice, accented and stripped. */
    public int variantCount() {
        return queries.size() * 2;
    }
}
