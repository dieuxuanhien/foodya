package com.foodya.backend.application.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Provider-facing generation request. The system instruction is carried separately from the
 * user content so the provider can apply it with system-level precedence; the candidate rows
 * carry explicit catalog identifiers and are the only items the model may recommend.
 */
public record AiDraftRequest(
        String systemInstruction,
        String userRequest,
        String conversationContext,
        String weatherSummary,
        BigDecimal maxShippingDistanceKm,
        List<AiRecommendationItemView> candidates
) {
}
