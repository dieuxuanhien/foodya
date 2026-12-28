package com.foodya.backend.evaluation.rag;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes the RAG evaluation report as stable, pretty-printed JSON. Key order is insertion order,
 * lists keep golden-set order, and no timestamps or random identifiers are emitted — two runs
 * that produce the same rankings produce byte-identical reports apart from the latency fields,
 * which are inherently machine-dependent and flagged as such.
 */
final class EvalReportWriter {

    static final Path DEFAULT_REPORT_PATH = Path.of("target", "rag-eval", "report.json");

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);

    private EvalReportWriter() {
    }

    record ConfigurationResult(String name, List<EvalMetrics.VariantResult> variants) {
    }

    static void write(Path reportPath,
                      String embeddingMode,
                      int retrievalDepth,
                      int warmupCalls,
                      int catalogRestaurants,
                      int catalogItems,
                      int catalogChunks,
                      GoldenSet goldenSet,
                      List<ConfigurationResult> configurations) throws IOException {
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("schemaVersion", 2);
        report.put("harness", "rag-eval");
        report.put("embeddings", embeddingMode);
        report.put("k", 10);
        report.put("retrievalDepth", retrievalDepth);
        report.put("warmupCalls", warmupCalls);

        Map<String, Object> golden = new LinkedHashMap<>();
        golden.put("queries", goldenSet.queries().size());
        golden.put("variants", goldenSet.variantCount());
        golden.put("coverage", new LinkedHashMap<>(goldenSet.coverage()));
        report.put("goldenSet", golden);

        Map<String, Object> catalog = new LinkedHashMap<>();
        catalog.put("restaurants", catalogRestaurants);
        catalog.put("items", catalogItems);
        // Unavailable items are neither indexed nor retrievable; the harness asserts that the
        // chunk count equals the available item count.
        catalog.put("availableItems", catalogChunks);
        catalog.put("chunks", catalogChunks);
        report.put("catalog", catalog);

        Map<String, Object> definitions = new LinkedHashMap<>();
        definitions.put("recallAt10",
                "mean fraction of distinct expected names found in the top 10 over variants with expected items");
        definitions.put("mrrAt10",
                "mean over variants with expected items of reciprocal rank of the first expected item in the top 10");
        definitions.put("groundedValidity",
                "fraction of returned candidates that exist in the catalog and satisfy every hard intent constraint "
                        + "(price bounds, cuisine, dietary, spicy/not-spicy, allergen). Weather and group size are soft "
                        + "preferences in the shipped scorer and are not validity constraints.");
        definitions.put("latencyP50Ms", "median latency of a single retrieval call, milliseconds");
        definitions.put("latencyP95Ms", "95th percentile latency of a single retrieval call, milliseconds");
        definitions.put("forbiddenViolations",
                "number of returned candidates whose name appears in the query's forbid_item_names");
        report.put("metricDefinitions", definitions);

        Map<String, Object> configs = new LinkedHashMap<>();
        for (ConfigurationResult configuration : configurations) {
            List<EvalMetrics.VariantResult> variants = configuration.variants();
            Map<String, Object> config = new LinkedHashMap<>();
            config.put("metrics", metrics(variants, goldenSet));
            config.put("byCategory", breakdown(EvalMetrics.groupByCategory(variants), goldenSet));
            config.put("byVariant", breakdown(EvalMetrics.groupByVariant(variants), goldenSet));
            config.put("queries", queryDetails(variants, forbiddenByQueryId(goldenSet)));
            configs.put(configuration.name(), config);
        }
        report.put("configurations", configs);
        report.put("latencyNote",
                "Latency fields vary by machine and container; every other field is reproducible for the same "
                        + "catalog, golden set and embedding backend.");

        Path parent = reportPath.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        OBJECT_MAPPER.writeValue(reportPath.toFile(), report);
    }

    private static Map<String, Object> metrics(List<EvalMetrics.VariantResult> variants, GoldenSet goldenSet) {
        Map<String, List<String>> forbidden = forbiddenByQueryId(goldenSet);
        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("recallAt10", ratio(EvalMetrics.meanRecallAt10(variants)));
        metrics.put("mrrAt10", ratio(EvalMetrics.meanMrrAt10(variants)));
        metrics.put("meetsRankingTargets", EvalMetrics.meanRecallAt10(variants) >= 0.80
                && EvalMetrics.meanMrrAt10(variants) >= 0.70);
        metrics.put("groundedValidity", ratio(EvalMetrics.groundedValidity(variants)));
        metrics.put("latencyP50Ms", EvalMetrics.percentileLatencyMillis(variants, 50));
        metrics.put("latencyP95Ms", EvalMetrics.percentileLatencyMillis(variants, 95));
        metrics.put("forbiddenViolations", EvalMetrics.forbiddenViolations(variants, forbidden));
        metrics.put("forbiddenViolatingVariants", EvalMetrics.forbiddenViolatingVariants(variants, forbidden));
        metrics.put("scoredVariants", EvalMetrics.scoredVariantCount(variants));
        metrics.put("evaluatedCandidates", EvalMetrics.evaluatedCandidates(variants));
        metrics.put("totalVariants", variants.size());
        return metrics;
    }

    private static Map<String, Object> breakdown(Map<String, List<EvalMetrics.VariantResult>> groups,
                                                 GoldenSet goldenSet) {
        Map<String, List<String>> forbidden = forbiddenByQueryId(goldenSet);
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, List<EvalMetrics.VariantResult>> entry : groups.entrySet()) {
            List<EvalMetrics.VariantResult> variants = entry.getValue();
            Map<String, Object> metrics = new LinkedHashMap<>();
            metrics.put("recallAt10", ratio(EvalMetrics.meanRecallAt10(variants)));
            metrics.put("mrrAt10", ratio(EvalMetrics.meanMrrAt10(variants)));
            metrics.put("groundedValidity", ratio(EvalMetrics.groundedValidity(variants)));
            metrics.put("latencyP50Ms", EvalMetrics.percentileLatencyMillis(variants, 50));
            metrics.put("latencyP95Ms", EvalMetrics.percentileLatencyMillis(variants, 95));
            metrics.put("forbiddenViolations", EvalMetrics.forbiddenViolations(variants, forbidden));
            metrics.put("scoredVariants", EvalMetrics.scoredVariantCount(variants));
            metrics.put("totalVariants", variants.size());
            out.put(entry.getKey(), metrics);
        }
        return out;
    }

    private static List<Map<String, Object>> queryDetails(List<EvalMetrics.VariantResult> variants,
                                                          Map<String, List<String>> forbidden) {
        List<Map<String, Object>> details = new ArrayList<>(variants.size());
        for (EvalMetrics.VariantResult variant : variants) {
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("id", variant.queryId());
            detail.put("category", variant.category());
            detail.put("variant", variant.variant());
            detail.put("prompt", variant.prompt());
            detail.put("expected", variant.expectedNames());
            detail.put("returned", variant.returnedNames());
            detail.put("firstExpectedRank", firstExpectedRank(variant));
            detail.put("forbiddenReturned", forbiddenReturned(variant, forbidden));
            detail.put("groundedValid", variant.groundedValid());
            detail.put("returnedCount", variant.returnedNames().size());
            detail.put("intentApplicable", variant.intentApplicable());
            details.add(detail);
        }
        return details;
    }

    private static int firstExpectedRank(EvalMetrics.VariantResult variant) {
        for (int index = 0; index < variant.returnedNames().size(); index++) {
            if (variant.expectedNames().contains(variant.returnedNames().get(index))) {
                return index + 1;
            }
        }
        return 0;
    }

    private static List<String> forbiddenReturned(EvalMetrics.VariantResult variant,
                                                  Map<String, List<String>> forbidden) {
        List<String> hits = new ArrayList<>();
        List<String> rules = forbidden.getOrDefault(variant.queryId(), List.of());
        for (String name : variant.returnedNames()) {
            if (rules.contains(name)) {
                hits.add(name);
            }
        }
        return hits;
    }

    static Map<String, List<String>> forbiddenByQueryId(GoldenSet goldenSet) {
        Map<String, List<String>> forbidden = new LinkedHashMap<>();
        for (GoldenSet.GoldenQuery query : goldenSet.queries()) {
            forbidden.put(query.id(), query.forbidItemNames());
        }
        return forbidden;
    }

    private static double ratio(double value) {
        return Math.round(value * 10_000.0) / 10_000.0;
    }
}
