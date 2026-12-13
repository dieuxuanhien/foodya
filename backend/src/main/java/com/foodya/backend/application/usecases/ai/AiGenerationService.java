package com.foodya.backend.application.usecases.ai;

import com.foodya.backend.application.dto.AiGenerationRequest;
import com.foodya.backend.application.dto.AiRecommendationItemView;
import com.foodya.backend.application.dto.RecommendationIntent;
import com.foodya.backend.application.ports.out.AiDraftPort;
import com.foodya.backend.application.ports.out.AiGenerationPort;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Set;

/**
 * Response generation module boundary: composes the provider prompt and turns the provider
 * draft into the user-facing summary, with deterministic fallbacks when the provider fails.
 *
 * <p>When an allergen constraint is active, the composed prompt carries a system instruction
 * that forbids asserting allergy safety — the model may only restate the allergen data it was
 * given. The confirmation disclaimer itself is appended deterministically by the orchestrator
 * (see {@link AllergenDisclaimer}), never left to the model.
 */
public class AiGenerationService implements AiGenerationPort {

    /**
     * System instruction section appended only while an allergen constraint is active. The
     * model may never call a dish safe; it may only repeat the allergen data supplied below.
     */
    static final String ALLERGEN_SAFETY_INSTRUCTION =
            "SAFETY RULE (allergen): Never claim or imply that a dish is safe for any allergy. "
                    + "Never use the words 'safe', 'an toàn' or 'không chứa' about allergens. "
                    + "You may only restate the allergen data explicitly provided with each "
                    + "candidate. Every response under an active allergen constraint already "
                    + "carries a fixed confirmation disclaimer telling the customer to confirm "
                    + "with the restaurant — do not add, alter or translate it, and do not add "
                    + "any disclaimer of your own.";

    private final AiDraftPort aiDraftPort;

    public AiGenerationService(AiDraftPort aiDraftPort) {
        this.aiDraftPort = aiDraftPort;
    }

    @Override
    public String generateSummary(AiGenerationRequest request) {
        String aiDraft = generateDraft(request);
        return buildSummary(aiDraft, request.recommendations(), request.intent());
    }

    private String generateDraft(AiGenerationRequest request) {
        String candidateText = request.recommendations().stream()
                .map(item -> item.menuItemName() + " @ " + item.restaurantName()
                        + " (distanceKm=" + safeDecimal(item.distanceKm())
                        + ", rating=" + safeDecimal(item.restaurantRating()) + ")"
                        + " allergens=" + allergenData(item))
                .reduce((a, b) -> a + ", " + b)
                .orElse("none");

        StringBuilder composedPrompt = new StringBuilder("User request: ").append(request.prompt())
                .append("\nRecent chat context: ").append(request.conversationContext())
                .append("\nWeather context: ").append(request.weatherSummary())
                .append("\nIntent hints: ").append(request.intent())
                .append("\nMax shipping distance km: ").append(request.maxShippingDistanceKm());

        // The safety rule is part of the standing system instruction: the model is never
        // permitted to assert that a dish is allergy-safe, whatever the turn.
        composedPrompt.append("\n").append(ALLERGEN_SAFETY_INSTRUCTION);

        if (request.excludedAllergens() != null && !request.excludedAllergens().isEmpty()) {
            composedPrompt.append("\nAllergen constraint (hard filter, active): the customer stated")
                    .append(" an allergy. Candidates containing these allergens, or whose allergen")
                    .append(" data is unknown or absent, have already been excluded: ")
                    .append(String.join(", ", request.excludedAllergens()))
                    .append(".");
        }

        composedPrompt.append("\nCatalog candidates: ").append(candidateText)
                .append("\nReturn plain text only, concise summary, internal catalog only.");

        try {
            return aiDraftPort.generateRecommendationDraft(composedPrompt.toString());
        } catch (Exception ex) {
            return null;
        }
    }

    private static String allergenData(AiRecommendationItemView item) {
        if (item.allergens() == null || item.allergens().isEmpty()) {
            // Empty is not safe. Tell the model the data is unknown rather than giving it an
            // empty list it could read as "contains nothing".
            return "[unknown]";
        }
        return "[" + String.join(", ", item.allergens()) + "]";
    }

    private String buildSummary(String aiDraft,
                                List<AiRecommendationItemView> recommendations,
                                RecommendationIntent intent) {
        if (intent.nearbyRestaurantQuery() && !recommendations.isEmpty()) {
            String nearby = recommendations.stream()
                    .map(item -> item.restaurantName() + " (" + safeDecimal(item.distanceKm()) + " km)")
                    .distinct()
                    .limit(3)
                    .reduce((a, b) -> a + ", " + b)
                    .orElse("none");
            return truncate("Nearby restaurants within delivery range: " + nearby, 400);
        }

        if (aiDraft != null && !aiDraft.isBlank()) {
            return truncate(aiDraft.replaceAll("\\s+", " ").trim(), 400);
        }

        if (recommendations.isEmpty()) {
            return "No matching menu items were found within active restaurants and shipping distance.";
        }
        String joined = recommendations.stream()
                .map(item -> item.menuItemName() + " @ " + item.restaurantName())
                .reduce((a, b) -> a + ", " + b)
                .orElse("items");
        return truncate("Recommended from active internal catalog: " + joined, 400);
    }

    private static String safeDecimal(BigDecimal value) {
        if (value == null) {
            return "n/a";
        }
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String truncate(String raw, int maxLen) {
        if (raw == null) {
            return null;
        }
        if (raw.length() <= maxLen) {
            return raw;
        }
        return raw.substring(0, maxLen);
    }
}
