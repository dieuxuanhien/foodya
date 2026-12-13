package com.foodya.backend.application.dto;

import java.math.BigDecimal;

public record AiRetrievalRequest(
        String prompt,
        String conversationContext,
        RecommendationIntent intent,
        BigDecimal lat,
        BigDecimal lng
) {
}
