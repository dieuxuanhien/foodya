package com.foodya.backend.application.dto;

import java.math.BigDecimal;
import java.util.List;

public record AiRetrievalResult(
        List<AiRecommendationItemView> recommendations,
        List<AiRetrievalCandidate> candidates,
        String weatherSummary,
        String weatherH3IndexRes8,
        BigDecimal maxShippingDistanceKm,
        AiRelaxationTrace relaxation
) {
}
