package com.foodya.backend.application.usecases.ai;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Reciprocal Rank Fusion (RRF) for combining ranked identifier lists.
 *
 * <p>RRF is rank-based rather than score-based, so a cosine similarity and a trigram score do
 * not have to be normalised onto a shared scale. Each list contributes
 * {@code 1 / (k + rank)} per document, with rank starting at one.
 *
 * <p>The default constant is {@value #DEFAULT_CONSTANT}, deliberately not the commonly cited
 * sixty. At twenty-item list lengths, a constant of sixty compresses the whole list into a
 * roughly thirty-percent score spread, which is too flat to reorder anything meaningfully.
 * The constant is configurable so it can be revisited when the corpus grows.
 */
public final class ReciprocalRankFusion {

    public static final int DEFAULT_CONSTANT = 10;

    private ReciprocalRankFusion() {
    }

    public static Map<UUID, Double> fuse(List<UUID> vectorRanks, List<UUID> lexicalRanks) {
        return fuse(vectorRanks, lexicalRanks, DEFAULT_CONSTANT);
    }

    /**
     * @param vectorRanks  identifiers ordered best first; missing or null entries are ignored
     * @param lexicalRanks identifiers ordered best first; missing or null entries are ignored
     * @param constant     the RRF constant; values below one fall back to the default
     * @return fused scores in descending order, with first-seen order breaking ties
     */
    public static Map<UUID, Double> fuse(List<UUID> vectorRanks, List<UUID> lexicalRanks, int constant) {
        int k = constant > 0 ? constant : DEFAULT_CONSTANT;
        Map<UUID, Double> scores = new LinkedHashMap<>();
        accumulate(vectorRanks, k, scores);
        accumulate(lexicalRanks, k, scores);

        List<Map.Entry<UUID, Double>> ordered = new ArrayList<>(scores.entrySet());
        ordered.sort(Map.Entry.<UUID, Double>comparingByValue().reversed());

        Map<UUID, Double> result = new LinkedHashMap<>();
        for (Map.Entry<UUID, Double> entry : ordered) {
            result.put(entry.getKey(), entry.getValue());
        }
        return Collections.unmodifiableMap(result);
    }

    private static void accumulate(List<UUID> ranked, int k, Map<UUID, Double> scores) {
        if (ranked == null || ranked.isEmpty()) {
            return;
        }
        Set<UUID> seen = new HashSet<>();
        int rank = 1;
        for (UUID id : ranked) {
            if (id == null || !seen.add(id)) {
                continue;
            }
            scores.merge(id, 1d / (k + rank), Double::sum);
            rank++;
        }
    }
}
