package com.foodya.backend.domain.value_objects;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * VALUE OBJECT: MenuItemMetadata
 *
 * Structured, author-supplied metadata for a menu item. Stored as JSONB on menu_items and
 * used by retrieval (dietary/allergen filtering, lexical search) and by the catalog chunk
 * builder. This is a description of the dish only — it deliberately excludes price,
 * availability and open state, which are volatile and belong in filters.
 *
 * Allergens are a POSITIVE list of what the dish contains. An empty list must never be
 * read as "safe"; items with unknown allergen data carry the explicit marker
 * {@link #UNKNOWN_ALLERGEN} so downstream filters can exclude them.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class MenuItemMetadata {

    /**
     * Marker for items whose allergen data has not been authored. Never treat as safe.
     */
    public static final String UNKNOWN_ALLERGEN = "unknown";

    private String nameVi;
    private String nameEn;
    private String descriptionVi;
    private String descriptionEn;
    private List<String> ingredients = new ArrayList<>();
    /** Positive list of allergens the dish contains; may contain {@link #UNKNOWN_ALLERGEN}. */
    private List<String> allergens = new ArrayList<>();
    private List<String> dietaryTags = new ArrayList<>();
    private String cuisineType;
    private List<String> mealTypes = new ArrayList<>();
    private Integer spicyLevel;
    private String servingSize;
    /** Weather/season labels the dish suits, e.g. {@code rainy}, {@code cold}, {@code hot}. */
    private List<String> seasonSuitability = new ArrayList<>();

    public String getNameVi() {
        return nameVi;
    }

    public void setNameVi(String nameVi) {
        this.nameVi = nameVi;
    }

    public String getNameEn() {
        return nameEn;
    }

    public void setNameEn(String nameEn) {
        this.nameEn = nameEn;
    }

    public String getDescriptionVi() {
        return descriptionVi;
    }

    public void setDescriptionVi(String descriptionVi) {
        this.descriptionVi = descriptionVi;
    }

    public String getDescriptionEn() {
        return descriptionEn;
    }

    public void setDescriptionEn(String descriptionEn) {
        this.descriptionEn = descriptionEn;
    }

    public List<String> getIngredients() {
        return ingredients;
    }

    public void setIngredients(List<String> ingredients) {
        this.ingredients = ingredients == null ? new ArrayList<>() : ingredients;
    }

    public List<String> getAllergens() {
        return allergens;
    }

    public void setAllergens(List<String> allergens) {
        this.allergens = allergens == null ? new ArrayList<>() : allergens;
    }

    public List<String> getDietaryTags() {
        return dietaryTags;
    }

    public void setDietaryTags(List<String> dietaryTags) {
        this.dietaryTags = dietaryTags == null ? new ArrayList<>() : dietaryTags;
    }

    public String getCuisineType() {
        return cuisineType;
    }

    public void setCuisineType(String cuisineType) {
        this.cuisineType = cuisineType;
    }

    public List<String> getMealTypes() {
        return mealTypes;
    }

    public void setMealTypes(List<String> mealTypes) {
        this.mealTypes = mealTypes == null ? new ArrayList<>() : mealTypes;
    }

    public Integer getSpicyLevel() {
        return spicyLevel;
    }

    public void setSpicyLevel(Integer spicyLevel) {
        this.spicyLevel = spicyLevel;
    }

    public String getServingSize() {
        return servingSize;
    }

    public void setServingSize(String servingSize) {
        this.servingSize = servingSize;
    }

    public List<String> getSeasonSuitability() {
        return seasonSuitability;
    }

    public void setSeasonSuitability(List<String> seasonSuitability) {
        this.seasonSuitability = seasonSuitability == null ? new ArrayList<>() : seasonSuitability;
    }

    /**
     * True when the allergen list intersects the given constraints, or when allergen data
     * is unknown (an unknown list can never be proven safe).
     */
    public boolean containsAnyAllergen(Set<String> constraints) {
        if (constraints == null || constraints.isEmpty()) {
            return false;
        }
        if (allergens.isEmpty()) {
            return true;
        }
        for (String allergen : allergens) {
            if (allergen == null) {
                continue;
            }
            String normalized = allergen.toLowerCase(Locale.ROOT);
            if (UNKNOWN_ALLERGEN.equals(normalized) || constraints.contains(normalized)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Lowercased, deduplicated ingredient list for chunk text and lexical search.
     */
    public Set<String> normalizedIngredients() {
        Set<String> out = new LinkedHashSet<>();
        for (String ingredient : ingredients) {
            if (ingredient != null && !ingredient.isBlank()) {
                out.add(ingredient.trim().toLowerCase());
            }
        }
        return out;
    }
}
