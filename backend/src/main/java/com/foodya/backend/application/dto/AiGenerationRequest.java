package com.foodya.backend.application.dto;

import java.math.BigDecimal;
import java.util.List;

public record AiGenerationRequest(
        String prompt,
        String conversationContext,
        String weatherSummary,
        List<AiRecommendationItemView> recommendations,
        RecommendationIntent intent,
        BigDecimal maxShippingDistanceKm
) {
}
