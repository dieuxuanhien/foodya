package com.foodya.backend.application.dto;

/**
 * One recommendation as emitted by the model: only a catalog identifier and a short reason.
 * Names, prices, images and availability are deliberately absent — the server renders them
 * from the database.
 */
public record AiRecommendationDraft(
        String menuItemId,
        String reason
) {
}
