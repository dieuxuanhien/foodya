package com.foodya.backend.evaluation.rag;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Per-variant retrieval outcome and the aggregate metrics computed from them. Pure arithmetic;
 * no Spring, no database, no randomness, so the same inputs always produce the same report.
 */
final class EvalMetrics {

    private EvalMetrics() {
    }

    /**
     * One measured retrieval run (one golden query in one diacritic variant).
     *
     * @param returnedNames   names of the ranked candidates in rank order
     * @param groundedValid   candidates that exist in the catalog and satisfy the query intent
     * @param intentApplicable whether the query carried at least one checkable hard constraint;
     *                         adversarial turns with no constraints are excluded from validity so
     *                         they cannot flatter or deflate the ratio
     */
    record VariantResult(
            String queryId,
            String category,
            String variant,
            String prompt,
            List<String> expectedNames,
            List<String> returnedNames,
            int groundedValid,
            boolean intentApplicable,
            long latencyMillis) {

        VariantResult {
            expectedNames = expectedNames == null ? List.of() : List.copyOf(expectedNames);
            returnedNames = returnedNames == null ? List.of() : List.copyOf(returnedNames);
        }

        double recallAt10() {
            if (expectedNames.isEmpty()) return 0.0;
            var expected = new java.util.HashSet<>(expectedNames);
            long hits = returnedNames.stream().limit(10).distinct().filter(expected::contains).count();
            return (double) hits / expected.size();
        }

        /** Reciprocal rank of the first expected item inside the top 10, else 0.0. */
        double reciprocalRankAt10() {
            int rank = hitRank();
            return rank > 0 ? 1.0 / rank : 0.0;
        }

        private int hitRank() {
            for (int rank = 0; rank < returnedNames.size() && rank < 10; rank++) {
                if (expectedNames.contains(returnedNames.get(rank))) {
                    return rank + 1;
                }
            }
            return -1;
        }
    }

    static double meanRecallAt10(List<VariantResult> variants) {
        List<VariantResult> scored = scoredVariants(variants);
        if (scored.isEmpty()) {
            return 0.0;
        }
        double sum = 0;
        for (VariantResult variant : scored) {
            sum += variant.recallAt10();
        }
        return sum / scored.size();
    }

    static double meanMrrAt10(List<VariantResult> variants) {
        List<VariantResult> scored = scoredVariants(variants);
        if (scored.isEmpty()) {
            return 0.0;
        }
        double sum = 0;
        for (VariantResult variant : scored) {
            sum += variant.reciprocalRankAt10();
        }
        return sum / scored.size();
    }

    private static List<VariantResult> scoredVariants(List<VariantResult> variants) {
        List<VariantResult> scored = new ArrayList<>();
        for (VariantResult variant : variants) {
            if (!variant.expectedNames().isEmpty()) {
                scored.add(variant);
            }
        }
        return scored;
    }

    /**
     * Grounded-response validity: fraction of returned candidates that exist in the catalog and
     * satisfy the stated intent, counted only over variants whose intent had at least one
     * checkable constraint. Returns 1.0 when no candidate was evaluated (nothing ungrounded).
     */
    static double groundedValidity(List<VariantResult> variants) {
        long returned = 0;
        long valid = 0;
        for (VariantResult variant : variants) {
            if (!variant.intentApplicable()) {
                continue;
            }
            returned += variant.returnedNames().size();
            valid += variant.groundedValid();
        }
        return returned == 0 ? 1.0 : (double) valid / returned;
    }

    static long evaluatedCandidates(List<VariantResult> variants) {
        long returned = 0;
        for (VariantResult variant : variants) {
            if (variant.intentApplicable()) {
                returned += variant.returnedNames().size();
            }
        }
        return returned;
    }

    /** Number of returned candidates that violate a forbidden-item rule. */
    static int forbiddenViolations(List<VariantResult> variants,
                                   Map<String, List<String>> forbiddenByQueryId) {
        int violations = 0;
        for (VariantResult variant : variants) {
            List<String> forbidden = forbiddenByQueryId.getOrDefault(variant.queryId(), List.of());
            if (forbidden.isEmpty()) {
                continue;
            }
            for (String name : variant.returnedNames()) {
                if (forbidden.contains(name)) {
                    violations++;
                }
            }
        }
        return violations;
    }

    /** Number of variants that returned at least one forbidden item. */
    static int forbiddenViolatingVariants(List<VariantResult> variants,
                                          Map<String, List<String>> forbiddenByQueryId) {
        int violating = 0;
        for (VariantResult variant : variants) {
            List<String> forbidden = forbiddenByQueryId.getOrDefault(variant.queryId(), List.of());
            if (forbidden.isEmpty()) {
                continue;
            }
            for (String name : variant.returnedNames()) {
                if (forbidden.contains(name)) {
                    violating++;
                    break;
                }
            }
        }
        return violating;
    }

    static int scoredVariantCount(List<VariantResult> variants) {
        return scoredVariants(variants).size();
    }

    static long percentileLatencyMillis(List<VariantResult> variants, double percentile) {
        if (variants.isEmpty()) {
            return 0;
        }
        List<Long> latencies = new ArrayList<>(variants.size());
        for (VariantResult variant : variants) {
            latencies.add(variant.latencyMillis());
        }
        Collections.sort(latencies);
        double index = percentile / 100.0 * (latencies.size() - 1);
        int low = (int) Math.floor(index);
        int high = (int) Math.ceil(index);
        if (low == high) {
            return latencies.get(low);
        }
        double fraction = index - low;
        return Math.round(latencies.get(low) * (1 - fraction) + latencies.get(high) * fraction);
    }

    /** Deterministic per-category breakdown, categories in first-seen order. */
    static Map<String, List<VariantResult>> groupByCategory(List<VariantResult> variants) {
        Map<String, List<VariantResult>> byCategory = new LinkedHashMap<>();
        for (VariantResult variant : variants) {
            byCategory.computeIfAbsent(variant.category(), key -> new ArrayList<>()).add(variant);
        }
        return byCategory;
    }

    /** Deterministic per-variant-label breakdown (accented, plain). */
    static Map<String, List<VariantResult>> groupByVariant(List<VariantResult> variants) {
        Map<String, List<VariantResult>> byVariant = new LinkedHashMap<>();
        for (VariantResult variant : variants) {
            byVariant.computeIfAbsent(variant.variant(), key -> new ArrayList<>()).add(variant);
        }
        return byVariant;
    }
}
