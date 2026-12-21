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
        Set<String> excludedAllergens
) {

    public AiRetrievalQuery {
        excludedAllergens = lowercased(excludedAllergens);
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

    /**
     * The constraints an empty-result relaxation ladder must never drop. Allergens are the only
     * such constraint today; exposing them here means a future ladder has to opt in explicitly
     * to violating safety rather than losing them through a generic reset.
     */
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
