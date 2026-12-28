package com.foodya.backend.application.usecases.ai;

import com.foodya.backend.application.dto.AiDraftRequest;
import com.foodya.backend.application.dto.AiDraftResult;
import com.foodya.backend.application.dto.AiGenerationRequest;
import com.foodya.backend.application.dto.AiGenerationResult;
import com.foodya.backend.application.dto.AiRecommendationChoice;
import com.foodya.backend.application.dto.AiRecommendationDraft;
import com.foodya.backend.application.dto.AiRecommendationItemView;
import com.foodya.backend.application.ports.out.AiDraftPort;
import com.foodya.backend.application.ports.out.AiGenerationPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Generation module: one schema-constrained provider call, then server-side validation.
 *
 * <p>The model receives a real system instruction (separate from the user content) and a list
 * of candidate rows with explicit catalog identifiers. It returns only identifiers and short
 * reasons. Any identifier absent from the request's candidate set is dropped, duplicates are
 * removed. An explicit empty answer is a refusal. Malformed choices and provider failures
 * fall back to the filtered catalog. Names, prices, images and restaurant
 * details are never read from model text.
 *
 * <p>When an allergen constraint is active the system instruction also names the excluded
 * labels and forbids asserting safety; the model may only restate the allergen data supplied
 * with each candidate row. The confirmation disclaimer itself is appended deterministically by
 * the orchestrator (see {@link AllergenDisclaimer}), never left to the model.
 */
public class AiGenerationService implements AiGenerationPort {

    private static final Logger LOG = LoggerFactory.getLogger(AiGenerationService.class);

    public static final String FALLBACK_MESSAGE = "Recommendation unavailable, fallback list returned.";
    public static final String NO_MATCH_MESSAGE =
            "No matching menu items were found within active restaurants and shipping distance.";

    private static final int MAX_ANSWER_LENGTH = 400;
    private static final int MAX_REASON_LENGTH = 160;

    private final AiDraftPort aiDraftPort;

    private final boolean generationEnabled;

    public AiGenerationService(AiDraftPort aiDraftPort) {
        this(aiDraftPort, true);
    }

    public AiGenerationService(AiDraftPort aiDraftPort, boolean generationEnabled) {
        this.aiDraftPort = aiDraftPort;
        this.generationEnabled = generationEnabled;
    }

    @Override
    public AiGenerationResult generate(AiGenerationRequest request) {
        List<AiRecommendationItemView> candidates = request.recommendations();
        boolean vi = AiNoMatchMessage.looksVietnamese(request.prompt());

        if (request.intent() != null && request.intent().nearbyRestaurantQuery() && !candidates.isEmpty()) {
            return deterministic(candidates, nearbySummary(candidates, vi), false, 0, 0, 0L);
        }

        if (candidates.isEmpty()) {
            // Never call the model with an empty candidate set: there is nothing it may
            // recommend, and a model answer would be pure invention.
            return new AiGenerationResult(vi ? AiNoMatchMessage.forRequest(request.prompt(), null) : NO_MATCH_MESSAGE,
                    List.of(), false, 0, 0, 0L);
        }

        if (!generationEnabled) {
            String summary = vi ? "Mình tìm thấy các món sau trong thực đơn."
                    : "Here are the matching menu items.";
            return deterministic(candidates, summary, false, 0, 0, 0L);
        }

        AiDraftResult draft = null;
        long startedAt = System.nanoTime();
        try {
            draft = aiDraftPort.generateRecommendationDraft(new AiDraftRequest(
                    AiGenerationSystemInstruction.forRequest(request.excludedAllergens()),
                    request.prompt(),
                    request.conversationContext(),
                    request.weatherSummary(),
                    request.maxShippingDistanceKm(),
                    candidates));
        } catch (Exception ex) {
            // Provider failure, timeout, rate limit or an open circuit breaker all degrade to
            // the deterministic path rather than failing the endpoint.
            LOG.warn("AI recommendation generation failed; using deterministic fallback ({})",
                    ex.getClass().getSimpleName());
            draft = null;
        }
        long latencyMillis = Math.max(0L, (System.nanoTime() - startedAt) / 1_000_000L);
        int promptTokens = draft == null ? 0 : draft.promptTokens();
        int completionTokens = draft == null ? 0 : draft.completionTokens();

        // A well-formed abstention must survive validation. Missing/malformed payloads have no answer.
        if (draft != null && draft.recommendations().isEmpty()
                && draft.answer() != null && !draft.answer().isBlank()) {
            return new AiGenerationResult(AiNoMatchMessage.forRequest(request.prompt(), null), List.of(),
                    false, promptTokens, completionTokens, latencyMillis);
        }
        List<AiRecommendationChoice> chosen = validate(draft, candidates);
        if (chosen.isEmpty()) {
            // Empty, malformed, or out-of-catalog model choices cannot be shown. Retrieval has
            // already filtered and ranked valid catalog candidates, so use that safe list.
            LOG.warn("AI returned no usable catalog choices (draftPresent={}, returnedChoices={}, candidates={})",
                    draft != null,
                    draft == null ? 0 : draft.recommendations().size(),
                    candidates.size());
            String summary = vi ? "Mình tìm được các món sau trong thực đơn. Bạn có thể xem thông tin từng món bên dưới."
                    : FALLBACK_MESSAGE;
            return deterministic(candidates, summary, true,
                    promptTokens, completionTokens, latencyMillis);
        }

        String answer = normalizeAnswer(draft == null ? null : draft.answer(), candidates, chosen);
        return new AiGenerationResult(answer, chosen, false, promptTokens, completionTokens, latencyMillis);
    }

    /**
     * Drops identifiers that were not in this request's candidate set, identifiers that do not
     * parse as UUIDs, and duplicates. Order is the model's order, which is its ranking.
     */
    private List<AiRecommendationChoice> validate(AiDraftResult draft, List<AiRecommendationItemView> candidates) {
        if (draft == null || draft.recommendations().isEmpty()) {
            return List.of();
        }

        List<AiRecommendationItemView> candidateSet = List.copyOf(candidates);
        Set<UUID> knownIds = new LinkedHashSet<>();
        for (AiRecommendationItemView candidate : candidates) {
            knownIds.add(candidate.menuItemId());
        }

        Set<UUID> seen = new LinkedHashSet<>();
        List<AiRecommendationChoice> chosen = new ArrayList<>();
        for (AiRecommendationDraft recommendation : draft.recommendations()) {
            UUID id = parseId(recommendation.menuItemId());
            if (id == null || !knownIds.contains(id) || !seen.add(id)) {
                continue;
            }
            String reason = truncate(normalizeWhitespace(recommendation.reason()), MAX_REASON_LENGTH);
            if (reason == null || reason.isBlank()) {
                reason = deterministicReason(candidateSet, id);
            }
            chosen.add(new AiRecommendationChoice(id, reason));
        }
        return chosen;
    }

    private static UUID parseId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static String deterministicReason(List<AiRecommendationItemView> candidates, UUID id) {
        for (AiRecommendationItemView candidate : candidates) {
            if (Objects.equals(candidate.menuItemId(), id)) {
                return truncate(candidate.reason(), MAX_REASON_LENGTH);
            }
        }
        return "relevant internal option";
    }

    private String normalizeAnswer(String rawAnswer,
                                   List<AiRecommendationItemView> candidates,
                                   List<AiRecommendationChoice> chosen) {
        String answer = truncate(normalizeWhitespace(rawAnswer), MAX_ANSWER_LENGTH);
        if (answer != null && !answer.isBlank()) {
            return answer;
        }
        // The model returned valid identifiers but no answer text. Fall back to a summary
        // composed from database names of the chosen items — never from model prose.
        Map<UUID, AiRecommendationItemView> byId = new LinkedHashMap<>();
        for (AiRecommendationItemView candidate : candidates) {
            byId.put(candidate.menuItemId(), candidate);
        }
        String joined = chosen.stream()
                .map(choice -> byId.get(choice.menuItemId()))
                .filter(Objects::nonNull)
                .map(item -> item.menuItemName() + " @ " + item.restaurantName())
                .limit(3)
                .reduce((a, b) -> a + ", " + b)
                .orElse("items");
        return truncate("Recommended from active internal catalog: " + joined, MAX_ANSWER_LENGTH);
    }

    private AiGenerationResult deterministic(List<AiRecommendationItemView> candidates,
                                             String summary,
                                             boolean fallbackFired,
                                             int promptTokens,
                                             int completionTokens,
                                             long latencyMillis) {
        List<AiRecommendationChoice> chosen = candidates.stream()
                .map(item -> new AiRecommendationChoice(
                        item.menuItemId(),
                        truncate(item.reason(), MAX_REASON_LENGTH)))
                .toList();
        return new AiGenerationResult(summary, chosen, fallbackFired, promptTokens, completionTokens, latencyMillis);
    }

    private String nearbySummary(List<AiRecommendationItemView> recommendations, boolean vi) {
        String nearby = recommendations.stream()
                .map(item -> item.restaurantName() + (item.distanceKm() == null ? "" : " (" + safeDecimal(item.distanceKm()) + " km)"))
                .distinct()
                .limit(3)
                .reduce((a, b) -> a + ", " + b)
                .orElse("none");
        if (recommendations.get(0).distanceKm() == null) {
            return vi ? "Bạn hãy chia sẻ vị trí để mình kiểm tra khoảng cách. Một số quán đang mở gồm " + nearby
                    : "Share your location to check distance. Open restaurants include " + nearby;
        }
        String prefix = vi ? "Các quán đang mở gần bạn, theo khoảng cách đường chim bay, gồm "
                : "Nearby open restaurants by straight-line distance include ";
        return truncate(prefix + nearby, MAX_ANSWER_LENGTH);
    }

    private static String normalizeWhitespace(String raw) {
        if (raw == null) {
            return null;
        }
        return raw.replaceAll("\\s+", " ").trim();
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
