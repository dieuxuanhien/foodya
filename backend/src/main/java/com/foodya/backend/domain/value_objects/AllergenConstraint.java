package com.foodya.backend.domain.value_objects;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * VALUE OBJECT: AllergenConstraint
 *
 * <p>Detects an allergy a customer states in a chat turn and turns it into the positive
 * allergen labels a dish would have to list to be unsafe. Detection works on accented and
 * diacritic-stripped Vietnamese as well as English.
 *
 * <p>A dietary preference ("I like peanuts", "gợi ý món chay") is deliberately not a
 * constraint. Only an explicit statement of allergy or avoidance ("dị ứng", "không ăn được",
 * "allergic to", "can't eat") activates one. Once active, it is a hard safety constraint that
 * retrieval must never relax.
 */
public final class AllergenConstraint {

    /**
     * Phrases that frame the rest of the turn as an allergy/avoidance statement. Normalised
     * (lowercase, diacritics stripped, punctuation collapsed to spaces).
     */
    private static final Set<String> TRIGGER_PHRASES = Set.of(
            "di ung",
            "khong an duoc",
            "khong the an",
            "khong dung duoc",
            "kieng",
            "allergic",
            "allergy",
            "can t eat",
            "cannot eat",
            "can not eat",
            "intolerant",
            "avoid eating",
            "avoid");

    /**
     * Allergen groups. The key is the canonical name; the value lists every spelling that may
     * appear in a prompt or as a positive allergen label on a menu item. When any alias is
     * detected, the whole group is excluded — a seafood allergy covers shrimp, fish and
     * shellfish too.
     */
    private static final Map<String, Set<String>> GROUPS = Map.of(
            "peanut", Set.of("peanut", "peanuts", "peanut oil", "dau phong", "lac"),
            "tree nut", Set.of("tree nut", "tree nuts", "almond", "almonds", "cashew", "cashews",
                    "walnut", "walnuts", "pistachio", "pistachios", "hazelnut", "hazelnuts", "hat cay"),
            "seafood", Set.of("seafood", "hai san", "shellfish", "shrimp", "prawn", "prawns",
                    "tom", "fish", "ca", "crab", "cua", "squid", "muc", "octopus", "oyster",
                    "hau", "clam", "ngheu", "mussel", "scallop", "so", "lobster", "tom hum"),
            "gluten", Set.of("gluten", "wheat", "lua mi", "bot mi"),
            "dairy", Set.of("dairy", "milk", "sua", "cheese", "pho mai", "butter"),
            "egg", Set.of("egg", "eggs", "trung"),
            "soy", Set.of("soy", "soya", "soybean", "dau nanh"),
            "sesame", Set.of("sesame", "vung"),
            "fish sauce", Set.of("fish sauce", "nuoc mam"));

    private AllergenConstraint() {
    }

    /**
     * Canonical allergen labels to exclude for a prompt. Empty when the prompt states no
     * allergy. The returned set is unmodifiable.
     */
    public static Set<String> detect(String prompt) {
        String normalizedPrompt = normalize(prompt);
        if (normalizedPrompt.isBlank() || !containsAnyTrigger(normalizedPrompt)) {
            return Set.of();
        }

        Set<String> allergens = new LinkedHashSet<>();
        for (Set<String> aliases : GROUPS.values()) {
            if (containsAnyAlias(normalizedPrompt, aliases)) {
                allergens.addAll(aliases);
            }
        }
        return Set.copyOf(allergens);
    }

    /**
     * True when the prompt explicitly states an allergy. Callers that only need the flag can
     * avoid materialising the label set, but must still use {@link #detect(String)} for the
     * constraint itself.
     */
    public static boolean isStated(String prompt) {
        String normalizedPrompt = normalize(prompt);
        return !normalizedPrompt.isBlank() && containsAnyTrigger(normalizedPrompt);
    }

    private static boolean containsAnyTrigger(String normalizedPrompt) {
        for (String trigger : TRIGGER_PHRASES) {
            if (containsPhrase(normalizedPrompt, trigger)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAnyAlias(String normalizedPrompt, Set<String> aliases) {
        for (String alias : aliases) {
            if (containsPhrase(normalizedPrompt, normalize(alias))) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsPhrase(String text, String phrase) {
        if (phrase.isBlank()) {
            return false;
        }
        Pattern pattern = Pattern.compile(
                "(?<![\\p{L}\\p{Nd}])" + Pattern.quote(phrase) + "(?![\\p{L}\\p{Nd}])");
        return pattern.matcher(text).find();
    }

    private static String normalize(String text) {
        if (text == null) {
            return "";
        }
        String lowered = text.toLowerCase(Locale.ROOT);
        String stripped = Normalizer.normalize(lowered, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd');
        return stripped.replaceAll("[^\\p{L}\\p{Nd}]+", " ").trim();
    }

    /**
     * A stable, comma-separated representation for persistence. Empty constraints persist as
     * the empty string.
     */
    public static String serialize(Set<String> allergens) {
        if (allergens == null || allergens.isEmpty()) {
            return "";
        }
        List<String> sorted = new ArrayList<>(allergens);
        sorted.sort(String::compareTo);
        return String.join(",", sorted);
    }

    /**
     * Parses a persisted constraint list. Blank or null input yields an empty set.
     */
    public static Set<String> deserialize(String serialized) {
        if (serialized == null || serialized.isBlank()) {
            return Set.of();
        }
        Set<String> allergens = new LinkedHashSet<>();
        for (String token : serialized.split(",")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty()) {
                allergens.add(trimmed);
            }
        }
        return Set.copyOf(allergens);
    }
}
