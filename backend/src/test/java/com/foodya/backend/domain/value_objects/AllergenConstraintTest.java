package com.foodya.backend.domain.value_objects;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Allergen detection is a safety boundary: a stated allergy must become a hard retrieval
 * constraint, in Vietnamese (accented or stripped) and in English. A passing mention of an
 * ingredient that is not framed as an allergy must not silently narrow the catalog.
 */
class AllergenConstraintTest {

    @Test
    void detectsVietnamesePeanutAllergyWithDiacritics() {
        Set<String> allergens = AllergenConstraint.detect("tôi dị ứng đậu phộng");

        assertThat(allergens).contains("peanut", "peanuts");
    }

    @Test
    void detectsVietnamesePeanutAllergyWithoutDiacritics() {
        Set<String> allergens = AllergenConstraint.detect("toi di ung dau phong");

        assertThat(allergens).contains("peanut", "peanuts");
    }

    @Test
    void detectsSeafoodAvoidanceAndExpandsToSeafoodIngredients() {
        Set<String> allergens = AllergenConstraint.detect("tôi không ăn được hải sản");

        assertThat(allergens).contains("seafood", "shrimp", "fish", "shellfish");
    }

    @Test
    void detectsEnglishAllergyStatements() {
        assertThat(AllergenConstraint.detect("I am allergic to peanuts"))
                .contains("peanut", "peanuts");
        assertThat(AllergenConstraint.detect("can't eat shellfish"))
                .contains("shellfish", "seafood");
        assertThat(AllergenConstraint.detect("allergic to gluten and dairy"))
                .contains("gluten", "dairy");
        assertThat(AllergenConstraint.detect("I avoid peanuts"))
                .contains("peanut", "peanuts");
    }

    @Test
    void ignoresIngredientsThatAreNotStatedAsAnAllergy() {
        assertThat(AllergenConstraint.detect("tôi thích đậu phộng")).isEmpty();
        assertThat(AllergenConstraint.detect("peanut sauce sounds nice")).isEmpty();
        assertThat(AllergenConstraint.detect("gợi ý món chay")).isEmpty();
    }

    @Test
    void blankAndNullPromptsCarryNoConstraint() {
        assertThat(AllergenConstraint.detect(null)).isEmpty();
        assertThat(AllergenConstraint.detect("   ")).isEmpty();
    }
}
