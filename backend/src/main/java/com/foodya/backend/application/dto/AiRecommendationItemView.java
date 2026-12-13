package com.foodya.backend.application.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * A recommendation card rendered from the database. Every field is catalog data; only
 * {@code reason} may originate from the model, and it is a short explanation — never a name,
 * price or availability claim.
 */
public record AiRecommendationItemView(
        UUID menuItemId,
        String menuItemName,
        UUID restaurantId,
        String restaurantName,
        BigDecimal price,
        BigDecimal distanceKm,
        BigDecimal restaurantRating,
        String reason,
        String imageUrl
) {

    public AiRecommendationItemView withReason(String newReason) {
        return new AiRecommendationItemView(
                menuItemId,
                menuItemName,
                restaurantId,
                restaurantName,
                price,
                distanceKm,
                restaurantRating,
                newReason,
                imageUrl);
    }
}
