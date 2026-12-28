package com.foodya.backend.application.dto;

import java.math.BigDecimal;

/**
 * A retrieval request for the evaluation seam. It carries only what retrieval needs: the current
 * turn, an optional location, and optional prior-turn context used for follow-up resolution.
 */
public record AiRetrievalRequest(
        String prompt,
        BigDecimal lat,
        BigDecimal lng,
        String conversationContext,
        AiPreviousTurn previous
) {
    public AiRetrievalRequest(String prompt, BigDecimal lat, BigDecimal lng, String conversationContext) {
        this(prompt, lat, lng, conversationContext, null);
    }
}
