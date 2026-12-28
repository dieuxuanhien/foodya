package com.foodya.backend.application.usecases;

import com.foodya.backend.application.dto.AiChatHistoryData;
import com.foodya.backend.application.dto.AiGenerationResult;
import com.foodya.backend.application.dto.AiChatResponseView;
import com.foodya.backend.application.dto.CreateAiChatRequest;
import com.foodya.backend.application.ports.out.AiChatHistoryPort;
import com.foodya.backend.application.ports.out.AiGenerationPort;
import com.foodya.backend.application.ports.out.AiRetrievalPort;
import com.foodya.backend.application.ports.out.UserAccountPort;
import com.foodya.backend.domain.value_objects.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The chat orchestration owns the allergen session state. These tests pin the three
 * acceptance behaviours that live above retrieval: a stated allergy is persisted on the chat
 * session and survives later turns, it is carried into retrieval, and every response under an
 * active constraint carries the fixed confirmation disclaimer.
 */
class AiRecommendationServiceAllergenTests {

    private static final String DISCLAIMER_VI =
            "Thông tin dị ứng chỉ mang tính tham khảo — vui lòng xác nhận với nhà hàng.";
    private static final String DISCLAIMER_EN =
            "Allergen information is indicative only — please confirm with the restaurant.";

    private AiRetrievalPort aiRetrievalPort;
    private AiGenerationPort aiGenerationPort;
    private UserAccountPort userAccountPort;
    private AiChatHistoryPort aiChatHistoryPort;
    private AiRecommendationService service;

    private UUID customerId;

    @BeforeEach
    void setUp() {
        aiRetrievalPort = mock(AiRetrievalPort.class);
        aiGenerationPort = mock(AiGenerationPort.class);
        userAccountPort = mock(UserAccountPort.class);
        aiChatHistoryPort = mock(AiChatHistoryPort.class);
        service = new AiRecommendationService(
                aiRetrievalPort, aiGenerationPort, userAccountPort, aiChatHistoryPort);

        customerId = UUID.randomUUID();
        when(userAccountPort.findById(customerId)).thenReturn(Optional.of(user()));
        when(aiRetrievalPort.parseIntent(anyString())).thenReturn(intent());
        when(aiChatHistoryPort.findTop3ByUserIdOrderByCreatedAtDesc(customerId)).thenReturn(List.of());
        when(aiRetrievalPort.retrieve(any())).thenReturn(retrievalResult());
        when(aiGenerationPort.generate(any())).thenReturn(
                new AiGenerationResult("Some recommendations.", List.of(), false, 0, 0, 0L));
        when(aiChatHistoryPort.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void aStatedAllergyIsPersistedOnTheChatSession() {
        service.createChat(customerId, new CreateAiChatRequest("toi di ung dau phong", null, null));

        ArgumentCaptor<AiChatHistoryData> captor = ArgumentCaptor.forClass(AiChatHistoryData.class);
        verify(aiChatHistoryPort).save(captor.capture());
        
        assertThat(captor.getValue().getExcludedAllergens()).contains("peanut");
    }

    @Test
    void thePersistedAllergyCarriesIntoSubsequentTurns() {
        AiChatHistoryData previous = new AiChatHistoryData();
        previous.setUserId(customerId);
        previous.setPrompt("toi di ung dau phong");
        previous.setResponseSummary("ok " + DISCLAIMER_VI);
        previous.setExcludedAllergens(Set.of("peanut","peanuts","shrimp"));
        when(aiChatHistoryPort.findTop3ByUserIdOrderByCreatedAtDesc(customerId))
                .thenReturn(List.of(previous));

        service.createChat(customerId, new CreateAiChatRequest("pho bo", null, null));

        ArgumentCaptor<com.foodya.backend.application.dto.AiRetrievalQuery> captor =
                ArgumentCaptor.forClass(com.foodya.backend.application.dto.AiRetrievalQuery.class);
        verify(aiRetrievalPort).retrieve(captor.capture());
        assertThat(captor.getValue().excludedAllergens()).contains("peanut", "peanuts", "shrimp");
    }

    @Test
    void aNewAllergyMergesWithThePersistedOne() {
        AiChatHistoryData previous = new AiChatHistoryData();
        previous.setUserId(customerId);
        previous.setPrompt("di ung dau phong");
        previous.setResponseSummary("ok");
        previous.setExcludedAllergens(Set.of("peanut"));
        when(aiChatHistoryPort.findTop3ByUserIdOrderByCreatedAtDesc(customerId))
                .thenReturn(List.of(previous));

        service.createChat(customerId, new CreateAiChatRequest("di ung hai san", null, null));

        ArgumentCaptor<com.foodya.backend.application.dto.AiRetrievalQuery> captor =
                ArgumentCaptor.forClass(com.foodya.backend.application.dto.AiRetrievalQuery.class);
        verify(aiRetrievalPort).retrieve(captor.capture());
        assertThat(captor.getValue().excludedAllergens()).contains("peanut", "seafood", "shrimp");
    }

    @Test
    void responsesUnderAnAllergenConstraintCarryTheVietnameseDisclaimer() {
        AiChatResponseView response = service.createChat(
                customerId, new CreateAiChatRequest("tôi dị ứng đậu phộng", null, null));

        assertThat(response.responseSummary()).contains(DISCLAIMER_VI);
    }

    @Test
    void responsesUnderAnEnglishAllergenConstraintCarryTheEnglishDisclaimer() {
        AiChatResponseView response = service.createChat(
                customerId, new CreateAiChatRequest("I am allergic to peanuts", null, null));

        assertThat(response.responseSummary()).contains(DISCLAIMER_EN);
    }

    @Test
    void responsesWithoutAnAllergenConstraintCarryNoDisclaimer() {
        AiChatResponseView response = service.createChat(
                customerId, new CreateAiChatRequest("pho bo", null, null));

        assertThat(response.responseSummary()).doesNotContain(DISCLAIMER_VI);
        assertThat(response.responseSummary()).doesNotContain(DISCLAIMER_EN);
    }

    @Test
    void aPersistedAllergyKeepsTheDisclaimerActiveOnLaterTurns() {
        AiChatHistoryData previous = new AiChatHistoryData();
        previous.setUserId(customerId);
        previous.setPrompt("di ung dau phong");
        previous.setResponseSummary("ok");
        previous.setExcludedAllergens(Set.of("peanut"));
        when(aiChatHistoryPort.findTop3ByUserIdOrderByCreatedAtDesc(customerId))
                .thenReturn(List.of(previous));

        AiChatResponseView response = service.createChat(
                customerId, new CreateAiChatRequest("mon nao re", null, null));

        assertThat(response.responseSummary()).contains(DISCLAIMER_VI);
    }

    private com.foodya.backend.domain.entities.UserAccount user() {
        com.foodya.backend.domain.entities.UserAccount account =
                new com.foodya.backend.domain.entities.UserAccount();
        account.setId(customerId);
        account.setRole(UserRole.CUSTOMER);
        return account;
    }

    private com.foodya.backend.application.dto.RecommendationIntent intent() {
        return new com.foodya.backend.application.dto.RecommendationIntent(
                false, false, false, false, Set.of(), Set.of(), null,
                com.foodya.backend.application.dto.MealTypePreference.ANY,
                null, null, null, null);
    }

    private com.foodya.backend.application.dto.AiRetrievalResult retrievalResult() {
        return new com.foodya.backend.application.dto.AiRetrievalResult(
                List.of(), List.of(), "not available", null, new BigDecimal("15"),
                com.foodya.backend.application.dto.AiRelaxationTrace.none());
    }
}
