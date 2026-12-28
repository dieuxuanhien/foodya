package com.foodya.backend.application.dto;

import java.util.List;

/**
 * Outcome of the generation module. {@code chosen} contains only validated catalog identifiers;
 * {@code fallbackFired} records that the deterministic scorer's list is being returned because
 * the model output was empty, malformed, unavailable or rate limited.
 */
public record AiGenerationResult(
        String summary,
        List<AiRecommendationChoice> chosen,
        boolean fallbackFired,
        int promptTokens,
        int completionTokens,
        long latencyMillis
) {

    public AiGenerationResult {
        chosen = chosen == null ? List.of() : List.copyOf(chosen);
    }
}
