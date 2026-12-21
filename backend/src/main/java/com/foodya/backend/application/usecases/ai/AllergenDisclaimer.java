package com.foodya.backend.application.usecases.ai;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The fixed confirmation disclaimer shown whenever an allergen constraint is active.
 *
 * <p>It is appended deterministically to the response, never left to the model. An allergy is
 * a medical risk: the app must never present its catalog data as a guarantee.
 */
public final class AllergenDisclaimer {

    public static final String VIETNAMESE =
            "Thông tin dị ứng chỉ mang tính tham khảo — vui lòng xác nhận với nhà hàng.";

    public static final String ENGLISH =
            "Allergen information is indicative only — please confirm with the restaurant.";

    private static final Pattern VIETNAMESE_DIACRITICS =
            Pattern.compile("[\\u00C0-\\u01B0\\u1EA0-\\u1EF9]");

    private static final Set<String> VIETNAMESE_WORDS = Set.of(
            "toi", "khong", "di ung", "dau phong", "hai san", "mon", "an", "goi y",
            "vui long", "nha hang", "minh", "ban", "cho", "gi", "nao");

    private AllergenDisclaimer() {
    }

    /**
     * The disclaimer in the language of the customer's prompt.
     */
    public static String forPrompt(String prompt) {
        return isVietnamese(prompt) ? VIETNAMESE : ENGLISH;
    }

    /**
     * Appends the disclaimer to a summary at most once. A blank summary becomes the
     * disclaimer alone, so the customer always sees it.
     */
    public static String append(String summary, String prompt) {
        String disclaimer = forPrompt(prompt);
        if (summary == null || summary.isBlank()) {
            return disclaimer;
        }
        if (summary.contains(disclaimer)) {
            return summary;
        }
        return summary + " " + disclaimer;
    }

    static boolean isVietnamese(String prompt) {
        if (prompt == null || prompt.isBlank()) {
            return false;
        }
        if (VIETNAMESE_DIACRITICS.matcher(prompt).find()) {
            return true;
        }
        String normalized = normalize(prompt);
        for (String word : VIETNAMESE_WORDS) {
            if (normalized.contains(" " + word + " ")
                    || normalized.startsWith(word + " ")
                    || normalized.endsWith(" " + word)
                    || normalized.equals(word)) {
                return true;
            }
        }
        return false;
    }

    private static String normalize(String text) {
        String lowered = text.toLowerCase(Locale.ROOT);
        String stripped = Normalizer.normalize(lowered, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd');
        return stripped.replaceAll("[^\\p{L}\\p{Nd}]+", " ").trim();
    }
}
