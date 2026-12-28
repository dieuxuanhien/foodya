package com.foodya.backend.domain.value_objects;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Allergens are a positive list of what the dish contains. This pins that an empty list and
 * the explicit unknown marker are unsafe under a constraint — never "safe by omission" — and
 * that the comparison does not depend on the casing an author used.
 */
class MenuItemMetadataTest {

    @Test
    void anEmptyAllergenListIsUnsafeUnderAConstraint() {
        MenuItemMetadata metadata = new MenuItemMetadata();
        metadata.setAllergens(List.of());

        assertThat(metadata.containsAnyAllergen(Set.of("peanut"))).isTrue();
    }

    @Test
    void theUnknownMarkerIsUnsafeWhateverItsCasing() {
        MenuItemMetadata metadata = new MenuItemMetadata();
        metadata.setAllergens(List.of("Unknown"));

        assertThat(metadata.containsAnyAllergen(Set.of("peanut"))).isTrue();
    }

    @Test
    void aMatchingAllergenIsDetectedCaseInsensitively() {
        MenuItemMetadata metadata = new MenuItemMetadata();
        metadata.setAllergens(List.of("Peanut", "Gluten"));

        assertThat(metadata.containsAnyAllergen(Set.of("peanut"))).isTrue();
    }

    @Test
    void aNonMatchingPositiveListIsSafe() {
        MenuItemMetadata metadata = new MenuItemMetadata();
        metadata.setAllergens(List.of("gluten", "dairy"));

        assertThat(metadata.containsAnyAllergen(Set.of("peanut"))).isFalse();
    }

    @Test
    void noConstraintExcludesNothing() {
        MenuItemMetadata metadata = new MenuItemMetadata();
        metadata.setAllergens(List.of());

        assertThat(metadata.containsAnyAllergen(Set.of())).isFalse();
        assertThat(metadata.containsAnyAllergen(null)).isFalse();
    }
}
