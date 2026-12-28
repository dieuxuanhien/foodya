package com.foodya.backend.application.dto;

import java.util.List;

/**
 * Parsed provider output. Malformed or empty output is represented by an empty recommendation
 * list; transport failures are surfaced as exceptions so the generation module can fall back
 * without ever returning unvalidated model text.
 */
public record AiDraftResult(
        List<AiRecommendationDraft> recommendations,
        String answer,
        int promptTokens,
        int completionTokens
) {

    public AiDraftResult {
        recommendations = recommendations == null ? List.of() : List.copyOf(recommendations);
    }

    public static AiDraftResult empty(int promptTokens, int completionTokens) {
        return new AiDraftResult(List.of(), null, promptTokens, completionTokens);
    }
}
