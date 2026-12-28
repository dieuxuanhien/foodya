package com.foodya.backend.evaluation.rag;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Eval-side ground truth. <strong>Deliberately independent of the production heuristics</strong>:
 * it reads the same catalog text the customer sees, but applies its own rules (for example, it
 * understands "không cay" as the negation the shipped scorer does not). Weakness found by this
 * comparison is a finding about retrieval/parsing, not something to tune away.
 */
final class EvalIntent {

    private EvalIntent() {
    }

    /**
     * The facts about one catalog item the harness needs to judge a candidate, resolved once when
     * the catalog is seeded.
     */
    record ItemFacts(
            UUID id,
            String name,
            String restaurantName,
            String cuisineType,
            BigDecimal price,
            boolean vegetarian,
            boolean spicy,
            List<String> allergens) {
    }

    // Allergen labels derived from the description. The eval catalog carries no authored
    // metadata, and production treats an empty allergen list as unsafe, so every item gets at
    // least one positive label. The explicit "none" marker means "no labelled allergen found".
    private static final Map<String, List<String>> ALLERGEN_ALIASES = new LinkedHashMap<>();

    static {
        ALLERGEN_ALIASES.put("peanut", List.of("dau phong"));
        ALLERGEN_ALIASES.put("seafood", List.of(
                "hai san", "tom", "cua", "muc", "ngheu", "hum", "luon",
                "sashimi", "sushi", "ca hoi", "ca ngu", "cha ca", "banh tom"));
        ALLERGEN_ALIASES.put("gluten", List.of(
                "banh mi", "mi", "pho", "bun", "banh", "ramen", "pasta", "pizza",
                "naan", "nem", "hao cao", "siu mai", "biryani"));
        ALLERGEN_ALIASES.put("dairy", List.of("pho mai", "sua", "kem", "milkshake"));
        ALLERGEN_ALIASES.put("egg", List.of("trung"));
        ALLERGEN_ALIASES.put("soy", List.of("dau hu", "dau nanh"));
        ALLERGEN_ALIASES.put("sesame", List.of("vung"));
        ALLERGEN_ALIASES.put("fish sauce", List.of("nuoc mam"));
    }

    /** Positive allergen labels for an item, never empty (uses the "none" marker). */
    static List<String> allergens(String name, String description) {
        String normalized = normalize(name + ' ' + description);
        List<String> labels = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : ALLERGEN_ALIASES.entrySet()) {
            for (String alias : entry.getValue()) {
                if (containsPhrase(normalized, alias)) {
                    labels.add(entry.getKey());
                    break;
                }
            }
        }
        if (labels.isEmpty()) {
            labels.add("none");
        }
        return List.copyOf(labels);
    }

    static boolean isVegetarian(String name, String description) {
        String normalized = normalize(name + ' ' + description);
        return containsPhrase(normalized, "chay")
                || containsPhrase(normalized, "vegetarian")
                || containsPhrase(normalized, "vegan")
                || containsPhrase(normalized, "dau hu");
    }

    static boolean isSpicy(String name, String description) {
        String normalized = normalize(name + ' ' + description);
        if (containsPhrase(normalized, "khong cay")
                || containsPhrase(normalized, "it cay")
                || containsPhrase(normalized, "khong ot")
                || containsPhrase(normalized, "not spicy")
                || containsPhrase(normalized, "mild")) {
            return false;
        }
        return containsPhrase(normalized, "cay")
                || containsPhrase(normalized, "spicy")
                || containsPhrase(normalized, "ot");
    }

    /** Whether the golden query carried at least one hard, item-checkable constraint. */
    static boolean hasCheckableIntent(Map<String, Object> intent) {
        return intent.containsKey("maxPrice")
                || intent.containsKey("minPrice")
                || intent.containsKey("cuisineType")
                || intent.containsKey("dietary")
                || intent.containsKey("allergen")
                || Boolean.TRUE.equals(intent.get("spicy"))
                || Boolean.TRUE.equals(intent.get("notSpicy"));
    }

    /**
     * True when {@code item} exists in the catalog and satisfies every hard constraint in the
     * query intent. Weather, group size and vague category hints are soft preferences in the
     * production ranking and are not treated as validity constraints here.
     */
    static boolean satisfies(Map<String, Object> intent, ItemFacts item) {
        if (item == null) {
            return false;
        }
        if (intent.containsKey("maxPrice")) {
            BigDecimal max = toBigDecimal(intent.get("maxPrice"));
            if (max != null && item.price().compareTo(max) > 0) {
                return false;
            }
        }
        if (intent.containsKey("minPrice")) {
            BigDecimal min = toBigDecimal(intent.get("minPrice"));
            if (min != null && item.price().compareTo(min) < 0) {
                return false;
            }
        }
        if (intent.get("cuisineType") instanceof String cuisine && !cuisine.isBlank()) {
            if (!item.cuisineType().equalsIgnoreCase(cuisine)) {
                return false;
            }
        }
        if (intent.get("dietary") instanceof String dietary
                && ("vegetarian".equalsIgnoreCase(dietary) || "vegan".equalsIgnoreCase(dietary))
                && !item.vegetarian()) {
            return false;
        }
        if (Boolean.TRUE.equals(intent.get("spicy")) && !item.spicy()) {
            return false;
        }
        if (Boolean.TRUE.equals(intent.get("notSpicy")) && item.spicy()) {
            return false;
        }
        if (intent.get("allergen") instanceof String group && !group.isBlank()) {
            String canonical = canonicalAllergen(group);
            if (item.allergens().contains(canonical)) {
                return false;
            }
        }
        return true;
    }

    static String canonicalAllergen(String group) {
        String normalized = normalize(group);
        if (normalized.startsWith("peanut")) {
            return "peanut";
        }
        return normalized;
    }

    private static boolean containsPhrase(String text, String phrase) {
        return (" " + text + " ").contains(" " + phrase + " ");
    }

    private static BigDecimal toBigDecimal(Object value) {
        if (value instanceof Number number) {
            return new BigDecimal(number.toString());
        }
        if (value instanceof String text) {
            try {
                return new BigDecimal(text);
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return null;
    }

    static String normalize(String text) {
        if (text == null) {
            return "";
        }
        return Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd')
                .replaceAll("[^\\p{L}\\p{Nd}]+", " ")
                .trim();
    }
}
