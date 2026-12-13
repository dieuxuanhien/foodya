package com.foodya.backend.application.dto;

import java.math.BigDecimal;

/**
 * Internal retrieval query used by the retrieval module. Distinct from the public
 * {@link AiRetrievalRequest} so the evaluation seam does not have to construct an intent.
 */
public record AiRetrievalQuery(
        String prompt,
        String conversationContext,
        RecommendationIntent intent,
        BigDecimal lat,
        BigDecimal lng
) {
}
