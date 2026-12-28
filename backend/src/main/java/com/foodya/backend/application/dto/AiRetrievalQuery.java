package com.foodya.backend.application.dto;

import java.math.BigDecimal;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Internal retrieval query used by the retrieval module. Distinct from the public
 * {@link AiRetrievalRequest} so the evaluation seam does not have to construct an intent.
 *
 * <p>{@link #excludedAllergens} is a hard safety constraint, not a ranking hint. It is carried
 * separately from {@link RecommendationIntent} so no relaxation path can drop it by accident:
 * see {@link #nonRelaxableConstraints()}.
 */
public record AiRetrievalQuery(
        String prompt,
        String conversationContext,
        RecommendationIntent intent,
        BigDecimal lat,
        BigDecimal lng,
        Set<String> excludedAllergens,
        int limit,
        AiPreviousTurn previous
) {

    public AiRetrievalQuery {
        excludedAllergens = lowercased(excludedAllergens);
        if (limit < 1 || limit > 10) throw new IllegalArgumentException("Invalid retrieval limit");
    }

    public AiRetrievalQuery(String prompt, String conversationContext, RecommendationIntent intent,
                            BigDecimal lat, BigDecimal lng, Set<String> excludedAllergens) {
        this(prompt, conversationContext, intent, lat, lng, excludedAllergens, 5, null);
    }

    /**
     * Query with no allergen constraint. Kept so callers that have not detected an allergy do
     * not have to spell out an empty set.
     */
    public AiRetrievalQuery(String prompt,
                            String conversationContext,
                            RecommendationIntent intent,
                            BigDecimal lat,
                            BigDecimal lng) {
        this(prompt, conversationContext, intent, lat, lng, Set.of());
    }

    /** Declared allergens remain a mandatory constraint across turns. */
    public Set<String> nonRelaxableConstraints() {
        return excludedAllergens;
    }

    public boolean hasAllergenConstraint() {
        return !excludedAllergens.isEmpty();
    }

    private static Set<String> lowercased(Set<String> values) {
        if (values == null || values.isEmpty()) {
            return Set.of();
        }
        return values.stream()
                .filter(value -> value != null && !value.isBlank())
                .map(value -> value.toLowerCase().trim())
                .collect(Collectors.toUnmodifiableSet());
    }
}
