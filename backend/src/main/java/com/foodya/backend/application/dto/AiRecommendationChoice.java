package com.foodya.backend.application.dto;

import java.util.UUID;

/**
 * A validated recommendation: the identifier survived validation against the request's
 * candidate set and the reason is the model's short explanation.
 */
public record AiRecommendationChoice(
        UUID menuItemId,
        String reason
) {
}
