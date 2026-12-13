package com.foodya.backend.application.usecases.ai;

import com.foodya.backend.application.dto.AiGenerationRequest;
import com.foodya.backend.application.dto.AiRecommendationItemView;
import com.foodya.backend.application.dto.RecommendationIntent;
import com.foodya.backend.application.ports.out.AiDraftPort;
import com.foodya.backend.application.ports.out.AiGenerationPort;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Response generation module boundary: composes the provider prompt and turns the provider
 * draft into the user-facing summary, with deterministic fallbacks when the provider fails.
 */
public class AiGenerationService implements AiGenerationPort {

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
                        + ", rating=" + safeDecimal(item.restaurantRating()) + ")")
                .reduce((a, b) -> a + ", " + b)
                .orElse("none");

        String composedPrompt = "User request: " + request.prompt()
                + "\nRecent chat context: " + request.conversationContext()
                + "\nWeather context: " + request.weatherSummary()
                + "\nIntent hints: " + request.intent()
                + "\nMax shipping distance km: " + request.maxShippingDistanceKm()
                + "\nCatalog candidates: " + candidateText
                + "\nReturn plain text only, concise summary, internal catalog only.";

        try {
            return aiDraftPort.generateRecommendationDraft(composedPrompt);
        } catch (Exception ex) {
            return null;
        }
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
