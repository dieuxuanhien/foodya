package com.foodya.backend.application.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record AiRecommendationItemView(
        UUID menuItemId,
        String menuItemName,
        UUID restaurantId,
        String restaurantName,
        BigDecimal price,
        BigDecimal distanceKm,
        BigDecimal restaurantRating,
        String reason,
        List<String> allergens
) {

    public AiRecommendationItemView {
        allergens = allergens == null ? List.of() : List.copyOf(allergens);
    }

    /**
     * Item view without allergen data. Allergen data is only needed by the generation prompt
     * so the model can restate it; the customer-facing response is unchanged.
     */
    public AiRecommendationItemView(UUID menuItemId,
                                    String menuItemName,
                                    UUID restaurantId,
                                    String restaurantName,
                                    BigDecimal price,
                                    BigDecimal distanceKm,
                                    BigDecimal restaurantRating,
                                    String reason) {
        this(menuItemId, menuItemName, restaurantId, restaurantName, price, distanceKm,
                restaurantRating, reason, List.of());
    }
}
