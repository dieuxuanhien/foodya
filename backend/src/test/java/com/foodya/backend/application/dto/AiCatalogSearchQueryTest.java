package com.foodya.backend.application.dto;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The retrieval query is the only way to reach the vector store. These tests pin the contract
 * that every filter travels on it, that the customer-facing factory insists on an active,
 * approved catalog, and that the value object cannot be mutated after construction.
 */
class AiCatalogSearchQueryTest {

    @Test
    void activeFactoryCarriesEveryFilterAndForcesActiveAndApproved() {
        List<Double> embedding = List.of(0.1, 0.2, 0.3);

        AiCatalogSearchQuery query = AiCatalogSearchQuery.active(
                embedding,
                40,
                Set.of("8928308280fffff"),
                new BigDecimal("80000"),
                new BigDecimal("4.5"),
                Set.of("vietnamese"),
                Set.of("peanut"));

        assertThat(query.embedding()).containsExactly(0.1, 0.2, 0.3);
        assertThat(query.limit()).isEqualTo(40);
        assertThat(query.activeOnly()).isTrue();
        assertThat(query.approvedOnly()).isTrue();
        assertThat(query.h3Cells()).containsExactly("8928308280fffff");
        assertThat(query.maxPrice()).isEqualByComparingTo("80000");
        assertThat(query.minRating()).isEqualByComparingTo("4.5");
        assertThat(query.cuisineTypes()).containsExactly("vietnamese");
        assertThat(query.excludedAllergens()).containsExactly("peanut");
    }

    @Test
    void nullCollectionsBecomeEmptyRatherThanSendingAnUnfilteredQuery() {
        AiCatalogSearchQuery query = new AiCatalogSearchQuery(
                null, 10, true, true, null, null, null, null, null);

        assertThat(query.embedding()).isEmpty();
        assertThat(query.h3Cells()).isEmpty();
        assertThat(query.cuisineTypes()).isEmpty();
        assertThat(query.excludedAllergens()).isEmpty();
    }

    @Test
    void rejectsAnEmptyOrNegativeLimit() {
        assertThatThrownBy(() -> AiCatalogSearchQuery.active(List.of(0.1), 0,
                Set.of(), null, null, Set.of(), Set.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("limit");
        assertThatThrownBy(() -> AiCatalogSearchQuery.active(List.of(0.1), -1,
                Set.of(), null, null, Set.of(), Set.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("limit");
    }

    @Test
    void defensivelyCopiesEmbeddingAndFilterCollections() {
        List<Double> embedding = new ArrayList<>(List.of(0.1, 0.2));
        Set<String> h3 = new HashSet<>(Set.of("cell-a"));
        Set<String> cuisine = new HashSet<>(Set.of("vietnamese"));
        Set<String> allergens = new HashSet<>(Set.of("peanut"));

        AiCatalogSearchQuery query = AiCatalogSearchQuery.active(
                embedding, 10, h3, null, null, cuisine, allergens);

        embedding.add(0.9);
        h3.add("cell-b");
        cuisine.add("japanese");
        allergens.add("shrimp");

        assertThat(query.embedding()).containsExactly(0.1, 0.2);
        assertThat(query.h3Cells()).containsExactly("cell-a");
        assertThat(query.cuisineTypes()).containsExactly("vietnamese");
        assertThat(query.excludedAllergens()).containsExactly("peanut");
    }

    @Test
    void lowercasesFilterValuesSoDatabaseComparisonIsCaseInsensitive() {
        AiCatalogSearchQuery query = AiCatalogSearchQuery.active(
                List.of(0.1), 10, Set.of("Cell-A"), null, null,
                Set.of("Vietnamese"), Set.of("Peanut"));

        assertThat(query.h3Cells()).containsExactly("cell-a");
        assertThat(query.cuisineTypes()).containsExactly("vietnamese");
        assertThat(query.excludedAllergens()).containsExactly("peanut");
    }
}
