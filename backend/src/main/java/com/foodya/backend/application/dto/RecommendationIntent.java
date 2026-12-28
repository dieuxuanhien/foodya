package com.foodya.backend.application.dto;

import java.math.BigDecimal;
import java.util.Set;

/** Parsed preferences and constraints. Declared allergens travel separately on AiRetrievalQuery. */
public record RecommendationIntent(
        boolean nearbyRestaurantQuery,
        boolean preferSpicy,
        boolean requireNotSpicy,
        boolean requireVegetarian,
        Set<String> requiredProteins,
        Set<String> excludedProteins,
        Boolean requireWarm,
        MealTypePreference mealTypePreference,
        BigDecimal minPrice,
        BigDecimal maxPrice,
        BigDecimal minRestaurantRating,
        Integer peopleCount) {

    public boolean hasHardConstraints() {
        return requireNotSpicy
                || requireVegetarian
                || !requiredProteins.isEmpty()
                || !excludedProteins.isEmpty()
                || requireWarm != null
                || minPrice != null
                || maxPrice != null
                || minRestaurantRating != null;
    }
}
