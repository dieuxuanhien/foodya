package com.foodya.backend.infrastructure.adapter.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.foodya.backend.application.dto.AiDraftRequest;
import com.foodya.backend.application.dto.AiDraftResult;
import com.foodya.backend.application.dto.AiRecommendationDraft;
import com.foodya.backend.application.dto.AiRecommendationItemView;
import com.foodya.backend.application.ports.out.AiDraftPort;
import com.foodya.backend.infrastructure.integration.GoogleAiStudioClient;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Provider adapter for the generation seam. It serialises candidate rows with explicit catalog
 * identifiers into the user content (the system instruction travels separately), then parses
 * the schema-constrained JSON that comes back. Anything that does not parse is returned as an
 * empty draft so the application layer falls back deterministically.
 */
@Component
public class AiDraftAdapter implements AiDraftPort {

    private final GoogleAiStudioClient googleAiStudioClient;
    private final ObjectMapper objectMapper;

    public AiDraftAdapter(GoogleAiStudioClient googleAiStudioClient, ObjectMapper objectMapper) {
        this.googleAiStudioClient = googleAiStudioClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public AiDraftResult generateRecommendationDraft(AiDraftRequest request) {
        String rawJson = googleAiStudioClient.generateRecommendationDraft(
                request.systemInstruction(),
                buildUserContent(request));
        return parse(rawJson);
    }

    String buildUserContent(AiDraftRequest request) {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("user_request", request.userRequest());
        root.put("conversation_context", request.conversationContext());
        root.put("weather", request.weatherSummary());
        if (request.maxShippingDistanceKm() != null) {
            root.put("max_shipping_distance_km", request.maxShippingDistanceKm());
        }

        ArrayNode candidates = root.putArray("candidates");
        for (AiRecommendationItemView candidate : request.candidates()) {
            ObjectNode row = candidates.addObject();
            row.put("menu_item_id", candidate.menuItemId().toString());
            row.put("name", candidate.menuItemName());
            row.put("restaurant", candidate.restaurantName());
            if (candidate.price() != null) {
                row.put("price", candidate.price());
            }
            if (candidate.distanceKm() != null) {
                row.put("distance_km", candidate.distanceKm());
            }
            if (candidate.restaurantRating() != null) {
                row.put("rating", candidate.restaurantRating());
            }
            // Allergens are a positive list of what the dish contains. An absent or empty list
            // is sent as the explicit "unknown" marker so the model cannot read it as safe.
            ArrayNode allergens = row.putArray("allergens");
            if (candidate.allergens() == null || candidate.allergens().isEmpty()) {
                allergens.add("unknown");
            } else {
                candidate.allergens().forEach(allergens::add);
            }
        }
        return root.toString();
    }

    AiDraftResult parse(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return AiDraftResult.empty(0, 0);
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(rawJson);
        } catch (Exception ex) {
            return AiDraftResult.empty(0, 0);
        }

        JsonNode usage = root.path("usageMetadata");
        int promptTokens = usage.path("promptTokenCount").asInt(0);
        int completionTokens = usage.path("candidatesTokenCount").asInt(0);

        try {
            JsonNode parts = root.path("candidates").path(0).path("content").path("parts");
            if (!parts.isArray() || parts.isEmpty()) {
                return AiDraftResult.empty(promptTokens, completionTokens);
            }
            String text = parts.get(0).path("text").asText("");
            if (text.isBlank()) {
                return AiDraftResult.empty(promptTokens, completionTokens);
            }

            JsonNode payload = objectMapper.readTree(text);
            List<AiRecommendationDraft> recommendations = new ArrayList<>();
            JsonNode nodes = payload.path("recommendations");
            if (!nodes.isArray()) {
                return AiDraftResult.empty(promptTokens, completionTokens);
            }
            for (JsonNode node : nodes) {
                recommendations.add(new AiRecommendationDraft(
                        node.path("menu_item_id").asText(null),
                        node.path("reason").asText(null)));
            }
            String answer = payload.path("answer").isTextual() ? payload.path("answer").asText() : null;
            return new AiDraftResult(recommendations, answer, promptTokens, completionTokens);
        } catch (Exception ex) {
            return AiDraftResult.empty(promptTokens, completionTokens);
        }
    }
}
