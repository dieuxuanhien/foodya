package com.foodya.backend.evaluation.rag;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Unit tests for the evaluation arithmetic. These run in the default build (no Docker) so the
 * metric definitions are verified even when the harness itself is skipped.
 */
class EvalMetricsTest {

    @Test
    void recallAndMrrRewardAnEarlyHitAndPunishAMiss() {
        EvalMetrics.VariantResult hitSecond = variant(
                "q1", "budget", List.of("A", "B"), List.of("C", "A", "D"), true, 1, 10);
        EvalMetrics.VariantResult miss = variant(
                "q2", "budget", List.of("Z"), List.of("C", "A"), true, 0, 10);
        EvalMetrics.VariantResult adversarial = variant(
                "q3", "adversarial", List.of(), List.of("A"), false, 0, 10);

        assertThat(hitSecond.recallAt10()).isEqualTo(0.5);
        assertThat(hitSecond.reciprocalRankAt10()).isEqualTo(0.5);
        assertThat(miss.recallAt10()).isEqualTo(0.0);
        assertThat(miss.reciprocalRankAt10()).isEqualTo(0.0);

        List<EvalMetrics.VariantResult> variants = List.of(hitSecond, miss, adversarial);
        assertThat(EvalMetrics.meanRecallAt10(variants)).isCloseTo(0.25, within(1e-9));
        assertThat(EvalMetrics.meanMrrAt10(variants)).isCloseTo(0.25, within(1e-9));
        assertThat(EvalMetrics.scoredVariantCount(variants)).isEqualTo(2);
    }

    @Test
    void recallOnlyCountsHitsInsideTheTopTen() {
        List<String> returned = List.of("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "A");
        EvalMetrics.VariantResult eleventh = variant("q", "budget", List.of("A"), returned, true, 0, 1);

        assertThat(eleventh.recallAt10()).isEqualTo(0.0);
        assertThat(eleventh.reciprocalRankAt10()).isEqualTo(0.0);
    }

    @Test
    void groundedValidityCountsCandidatesNotQueries() {
        EvalMetrics.VariantResult partial = variant(
                "q1", "budget", List.of("A"), List.of("A", "B", "C"), true, 2, 1);
        EvalMetrics.VariantResult perfect = variant(
                "q2", "budget", List.of("A"), List.of("A", "B"), true, 2, 1);
        EvalMetrics.VariantResult notApplicable = variant(
                "q3", "adversarial", List.of(), List.of("C", "D"), false, 0, 1);

        List<EvalMetrics.VariantResult> variants = List.of(partial, perfect, notApplicable);

        assertThat(EvalMetrics.groundedValidity(variants)).isCloseTo(4.0 / 5.0, within(1e-9));
        assertThat(EvalMetrics.evaluatedCandidates(variants)).isEqualTo(5);
    }

    @Test
    void forbiddenViolationsCountReturnedCandidatesAndVariants() {
        Map<String, List<String>> forbidden = new LinkedHashMap<>();
        forbidden.put("q1", List.of("X", "Y"));

        List<EvalMetrics.VariantResult> variants = List.of(
                variant("q1", "dietary", List.of("A"), List.of("X", "A", "Y"), true, 3, 1),
                variant("q1", "dietary", List.of("A"), List.of("A", "Z"), true, 2, 1));

        assertThat(EvalMetrics.forbiddenViolations(variants, forbidden)).isEqualTo(2);
        assertThat(EvalMetrics.forbiddenViolatingVariants(variants, forbidden)).isEqualTo(1);
    }

    @Test
    void percentilesUseLinearInterpolation() {
        List<EvalMetrics.VariantResult> variants = List.of(
                variant("q1", "a", List.of(), List.of(), false, 0, 10),
                variant("q2", "a", List.of(), List.of(), false, 0, 20),
                variant("q3", "a", List.of(), List.of(), false, 0, 30),
                variant("q4", "a", List.of(), List.of(), false, 0, 40));

        assertThat(EvalMetrics.percentileLatencyMillis(variants, 50)).isEqualTo(25);
        assertThat(EvalMetrics.percentileLatencyMillis(variants, 95)).isEqualTo(39);
    }

    private static EvalMetrics.VariantResult variant(String id,
                                                     String category,
                                                     List<String> expected,
                                                     List<String> returned,
                                                     boolean intentApplicable,
                                                     int groundedValid,
                                                     long latencyMillis) {
        return new EvalMetrics.VariantResult(
                id, category, "accented", "prompt", expected, returned,
                groundedValid, intentApplicable, latencyMillis);
    }
}
