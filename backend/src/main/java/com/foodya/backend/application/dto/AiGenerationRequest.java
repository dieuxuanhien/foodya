package com.foodya.backend.application.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

public record AiGenerationRequest(
        String prompt,
        String conversationContext,
        String weatherSummary,
        List<AiRecommendationItemView> recommendations,
        RecommendationIntent intent,
        BigDecimal maxShippingDistanceKm,
        Set<String> excludedAllergens
) {

    public AiGenerationRequest {
        excludedAllergens = excludedAllergens == null ? Set.of() : Set.copyOf(excludedAllergens);
    }

    /**
     * Request without an allergen constraint. Kept for the no-allergy path and for callers that
     * predate allergen handling.
     */
    public AiGenerationRequest(String prompt,
                               String conversationContext,
                               String weatherSummary,
                               List<AiRecommendationItemView> recommendations,
                               RecommendationIntent intent,
                               BigDecimal maxShippingDistanceKm) {
        this(prompt, conversationContext, weatherSummary, recommendations, intent,
                maxShippingDistanceKm, Set.of());
    }
}
