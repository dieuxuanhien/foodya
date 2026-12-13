package com.foodya.backend.application.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The retrieval query carried to the vector store. Every filter the database must apply
 * before similarity ordering travels on this object: there is no unfiltered retrieval path.
 *
 * <p>{@link #active} is the only factory intended for customer-facing retrieval; it forces
 * {@code activeOnly} and {@code approvedOnly} so an inactive or unapproved catalog row can
 * never be recommended, whatever a caller passes.
 *
 * <p>Filter values are lowercased so the SQL comparison in the adapter does not depend on
 * how the intent parser spelled a cuisine or allergen. Collections are defensively copied —
 * a query value object must not change after it is handed to a port.
 */
public record AiCatalogSearchQuery(
        List<Double> embedding,
        int limit,
        boolean activeOnly,
        boolean approvedOnly,
        Set<String> h3Cells,
        BigDecimal maxPrice,
        BigDecimal minRating,
        Set<String> cuisineTypes,
        Set<String> excludedAllergens
) {

    public AiCatalogSearchQuery {
        if (limit <= 0) {
            throw new IllegalArgumentException("limit must be positive, got " + limit);
        }
        embedding = embedding == null ? List.of() : List.copyOf(embedding);
        h3Cells = lowercased(h3Cells);
        cuisineTypes = lowercased(cuisineTypes);
        excludedAllergens = lowercased(excludedAllergens);
    }

    /**
     * Customer-facing retrieval: the item and its restaurant must both be active and the
     * restaurant approved. There is deliberately no variant that drops these flags.
     */
    public static AiCatalogSearchQuery active(List<Double> embedding,
                                              int limit,
                                              Set<String> h3Cells,
                                              BigDecimal maxPrice,
                                              BigDecimal minRating,
                                              Set<String> cuisineTypes,
                                              Set<String> excludedAllergens) {
        return new AiCatalogSearchQuery(embedding, limit, true, true,
                h3Cells, maxPrice, minRating, cuisineTypes, excludedAllergens);
    }

    private static Set<String> lowercased(Set<String> values) {
        if (values == null) {
            return Set.of();
        }
        return values.stream()
                .filter(value -> value != null && !value.isBlank())
                .map(value -> value.toLowerCase().trim())
                .collect(Collectors.toUnmodifiableSet());
    }
}
