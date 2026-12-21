package com.foodya.backend.application.dto;

import java.math.BigDecimal;
import java.util.Set;

/**
 * The parsed intent of a customer turn. Hard constraints (spiciness, budget, rating) narrow
 * the candidate set deterministically and are relaxed by the empty-result ladder when nothing
 * matches. Allergen constraints are NOT carried here: they are a safety filter, never a
 * ranking signal, and travel separately so no relaxation path can ever touch them.
 */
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
