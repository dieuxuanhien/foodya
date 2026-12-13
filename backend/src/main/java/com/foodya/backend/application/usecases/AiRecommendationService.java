package com.foodya.backend.application.usecases;

import com.foodya.backend.application.dto.AiChatHistoryData;
import com.foodya.backend.application.dto.AiChatHistoryView;
import com.foodya.backend.application.dto.AiChatResponseView;
import com.foodya.backend.application.dto.AiGenerationRequest;
import com.foodya.backend.application.dto.AiRecommendationItemView;
import com.foodya.backend.application.dto.AiRetrievalCandidate;
import com.foodya.backend.application.dto.AiRetrievalQuery;
import com.foodya.backend.application.dto.AiRetrievalRequest;
import com.foodya.backend.application.dto.AiRetrievalResult;
import com.foodya.backend.application.dto.CreateAiChatRequest;
import com.foodya.backend.application.dto.RecommendationIntent;
import com.foodya.backend.application.exception.NotFoundException;
import com.foodya.backend.application.ports.in.AiRecommendationUseCase;
import com.foodya.backend.application.ports.in.AiRetrievalUseCase;
import com.foodya.backend.application.ports.out.AiChatHistoryPort;
import com.foodya.backend.application.ports.out.AiGenerationPort;
import com.foodya.backend.application.ports.out.AiRetrievalPort;
import com.foodya.backend.application.ports.out.UserAccountPort;
import com.foodya.backend.application.usecases.ai.AllergenDisclaimer;
import com.foodya.backend.application.usecases.ai.AiIntentRetrievalService;
import com.foodya.backend.domain.value_objects.AllergenConstraint;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Thin orchestration facade implementing the customer chat use case. Delegates intent
 * parsing and retrieval to {@link AiIntentRetrievalService}, generation and history
 * persistence to the other AI modules.
 *
 * <p>Allergen handling lives here because it is session state, not a per-turn intent: a stated
 * allergy is detected, persisted on the chat history, merged into every later turn of the same
 * session, and every response produced under an active constraint carries the fixed
 * confirmation disclaimer. The constraint itself is applied as a hard filter in retrieval and
 * is never relaxed.
 */
public class AiRecommendationService implements AiRecommendationUseCase, AiRetrievalUseCase {

    private final AiRetrievalPort aiRetrievalPort;
    private final AiGenerationPort aiGenerationPort;
    private final UserAccountPort userAccountPort;
    private final AiChatHistoryPort aiChatHistoryPort;

    public AiRecommendationService(AiRetrievalPort aiRetrievalPort,
                                   AiGenerationPort aiGenerationPort,
                                   UserAccountPort userAccountPort,
                                   AiChatHistoryPort aiChatHistoryPort) {
        this.aiRetrievalPort = aiRetrievalPort;
        this.aiGenerationPort = aiGenerationPort;
        this.userAccountPort = userAccountPort;
        this.aiChatHistoryPort = aiChatHistoryPort;
    }

    @Override
    public AiChatResponseView createChat(UUID customerUserId, CreateAiChatRequest request) {
        userAccountPort.findById(customerUserId)
                .orElseThrow(() -> new NotFoundException("user not found"));
        String normalizedPrompt = request.prompt().trim();
        Set<String> excludedAllergens = resolveExcludedAllergens(customerUserId, normalizedPrompt);
        String conversationContext = recentConversationContext(customerUserId);
        RecommendationIntent intent = aiRetrievalPort.parseIntent(normalizedPrompt);
        AiRetrievalResult result = aiRetrievalPort.retrieve(
                new AiRetrievalQuery(normalizedPrompt, conversationContext, intent,
                        request.lat(), request.lng(), excludedAllergens));

        String responseSummary = aiGenerationPort.generateSummary(new AiGenerationRequest(
                normalizedPrompt,
                conversationContext,
                result.weatherSummary(),
                result.recommendations(),
                intent,
                result.maxShippingDistanceKm(),
                excludedAllergens));
        if (!excludedAllergens.isEmpty()) {
            responseSummary = AllergenDisclaimer.append(responseSummary, normalizedPrompt);
        }

        AiChatHistoryData history = new AiChatHistoryData();
        history.setUserId(customerUserId);
        history.setPrompt(normalizedPrompt);
        history.setResponseSummary(responseSummary);
        history.setContextLatitude(request.lat());
        history.setContextLongitude(request.lng());
        history.setWeatherH3IndexRes8(result.weatherH3IndexRes8());
        history.setExcludedAllergens(excludedAllergens);
        AiChatHistoryData saved = aiChatHistoryPort.save(history);

        return new AiChatResponseView(
                saved.getId(),
                saved.getPrompt(),
                saved.getResponseSummary(),
                result.recommendations(),
                saved.getCreatedAt()
        );
    }

    @Override
    public List<AiChatHistoryView> history(UUID customerUserId) {
        return aiChatHistoryPort.findByUserIdOrderByCreatedAtDesc(customerUserId)
                .stream()
                .map(chat -> new AiChatHistoryView(chat.getId(), chat.getPrompt(), chat.getResponseSummary(), chat.getCreatedAt()))
                .toList();
    }

    /**
     * Evaluation seam. Returns the ranked candidate list produced by the shipped deterministic
     * ranking without invoking the language model. Scores are rank-derived (higher is better), so
     * callers can measure ordering without a generation round-trip.
     */
    @Override
    public List<AiRetrievalCandidate> retrieve(AiRetrievalRequest request) {
        String prompt = request.prompt() == null ? "" : request.prompt().trim();
        RecommendationIntent intent = aiRetrievalPort.parseIntent(prompt);
        Set<String> excludedAllergens = new LinkedHashSet<>(AllergenConstraint.detect(prompt));
        excludedAllergens.addAll(AllergenConstraint.detect(request.conversationContext()));
        AiRetrievalResult result = aiRetrievalPort.retrieve(
                new AiRetrievalQuery(prompt, request.conversationContext(), intent,
                        request.lat(), request.lng(), excludedAllergens));
        List<AiRecommendationItemView> recommendations = result.recommendations();
        List<AiRetrievalCandidate> candidates = new ArrayList<>(recommendations.size());
        for (int i = 0; i < recommendations.size(); i++) {
            candidates.add(new AiRetrievalCandidate(
                    recommendations.get(i).menuItemId(),
                    recommendations.size() - i));
        }
        return candidates;
    }

    /**
     * The allergen constraint active for this turn: the one persisted by the most recent turn
     * of this chat session, merged with any allergy stated now. Once stated, an allergy is
     * never dropped for the remainder of the session.
     */
    private Set<String> resolveExcludedAllergens(UUID customerUserId, String prompt) {
        Set<String> constraints = new LinkedHashSet<>(persistedAllergenConstraints(customerUserId));
        constraints.addAll(AllergenConstraint.detect(prompt));
        return Set.copyOf(constraints);
    }

    private Set<String> persistedAllergenConstraints(UUID customerUserId) {
        List<AiChatHistoryData> recent =
                aiChatHistoryPort.findByUserIdOrderByCreatedAtDesc(customerUserId);
        if (recent == null || recent.isEmpty()) {
            return Set.of();
        }
        Set<String> persisted = recent.get(0).getExcludedAllergens();
        return persisted == null ? Set.of() : persisted;
    }

    private String recentConversationContext(UUID customerUserId) {
        List<AiChatHistoryData> recent = aiChatHistoryPort.findByUserIdOrderByCreatedAtDesc(customerUserId)
                .stream()
                .limit(3)
                .toList();
        if (recent.isEmpty()) {
            return "none";
        }

        List<String> lines = new ArrayList<>();
        for (int i = recent.size() - 1; i >= 0; i--) {
            AiChatHistoryData chat = recent.get(i);
            lines.add("Q: " + truncate(chat.getPrompt(), 120));
            lines.add("A: " + truncate(chat.getResponseSummary(), 180));
        }
        return truncate(String.join(" | ", lines), 700);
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
