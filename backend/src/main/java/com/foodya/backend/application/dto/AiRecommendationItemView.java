package com.foodya.backend.application.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * A recommendation card rendered from the database. Every field is catalog data; only
 * {@code reason} may originate from the model, and it is a short explanation — never a name,
 * price or availability claim.
 *
 * <p>{@code allergens} carries the item's positive allergen list so the generation prompt can
 * restate it; the customer-facing response is unchanged by it.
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
        List<String> allergens,
        String imageUrl
) {

    public AiRecommendationItemView {
        allergens = allergens == null ? List.of() : List.copyOf(allergens);
    }

    /**
     * View without allergen or image data. Kept for the deterministic path and callers that
     * predate allergen handling.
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
                restaurantRating, reason, List.of(), null);
    }

    public AiRecommendationItemView(UUID menuItemId,
                                    String menuItemName,
                                    UUID restaurantId,
                                    String restaurantName,
                                    BigDecimal price,
                                    BigDecimal distanceKm,
                                    BigDecimal restaurantRating,
                                    String reason,
                                    String imageUrl) {
        this(menuItemId, menuItemName, restaurantId, restaurantName, price, distanceKm,
                restaurantRating, reason, List.of(), imageUrl);
    }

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
                allergens,
                imageUrl);
    }
}
