package com.foodya.backend.application.usecases.ai;

import com.foodya.backend.application.dto.AiDraftRequest;
import com.foodya.backend.application.dto.AiDraftResult;
import com.foodya.backend.application.dto.AiGenerationRequest;
import com.foodya.backend.application.dto.AiGenerationResult;
import com.foodya.backend.application.dto.AiRecommendationDraft;
import com.foodya.backend.application.dto.AiRecommendationItemView;
import com.foodya.backend.application.dto.MealTypePreference;
import com.foodya.backend.application.dto.RecommendationIntent;
import com.foodya.backend.application.ports.out.AiDraftPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Grounding contract: the model receives a system instruction separate from the user content,
 * may only return identifiers from the request's candidate set, and never supplies catalogue
 * facts. Anything unusable degrades to the deterministic list with MSG-011.
 */
class AiGenerationServiceTest {

    private AiDraftPort aiDraftPort;
    private AiGenerationService service;

    private final AiRecommendationItemView phoBo =
            recommendation("Phở Bò", "Quán Phở Sài Gòn", "65000", "2.00");
    private final AiRecommendationItemView phoGa =
            recommendation("Phở Gà", "Quán Phở Sài Gòn", "62000", "2.00");

    @BeforeEach
    void setUp() {
        aiDraftPort = mock(AiDraftPort.class);
        service = new AiGenerationService(aiDraftPort);
    }

    @Test
    void systemInstructionIsSeparateFromUserContentAndCarriesTheGroundingRules() {
        when(aiDraftPort.generateRecommendationDraft(any(AiDraftRequest.class)))
                .thenReturn(new AiDraftResult(
                        List.of(new AiRecommendationDraft(phoBo.menuItemId().toString(), "warm bowl")),
                        "Thử phở bò nhé", 100, 20));

        service.generate(request(intent(false), List.of(phoBo)));

        ArgumentCaptor<AiDraftRequest> captor = ArgumentCaptor.forClass(AiDraftRequest.class);
        verify(aiDraftPort).generateRecommendationDraft(captor.capture());
        AiDraftRequest sent = captor.getValue();

        assertThat(sent.userRequest()).isEqualTo("pho for lunch");
        assertThat(sent.systemInstruction()).isNotBlank();
        assertThat(sent.systemInstruction().toLowerCase())
                .contains("must not invent dishes, prices, restaurants or availability")
                .contains("broad or underspecified")
                .contains("exact menu_item_id")
                .contains("allergy")
                .contains("nothing matched")
                .contains("json");
        assertThat(sent.candidates())
                .extracting(AiRecommendationItemView::menuItemId)
                .containsExactly(phoBo.menuItemId());
    }

    @Test
    void validatedChoicesAreReturnedWithTheModelsAnswer() {
        when(aiDraftPort.generateRecommendationDraft(any(AiDraftRequest.class)))
                .thenReturn(new AiDraftResult(
                        List.of(new AiRecommendationDraft(phoBo.menuItemId().toString(), "warm bowl")),
                        "  Thử phở bò   nhé ", 100, 20));

        AiGenerationResult result = service.generate(request(intent(false), List.of(phoBo, phoGa)));

        assertThat(result.fallbackFired()).isFalse();
        assertThat(result.summary()).isEqualTo("Thử phở bò nhé");
        assertThat(result.chosen()).hasSize(1);
        assertThat(result.chosen().get(0).menuItemId()).isEqualTo(phoBo.menuItemId());
        assertThat(result.chosen().get(0).reason()).isEqualTo("warm bowl");
        assertThat(result.promptTokens()).isEqualTo(100);
        assertThat(result.completionTokens()).isEqualTo(20);
        assertThat(result.latencyMillis()).isGreaterThanOrEqualTo(0L);
    }

    @Test
    void fabricatedIdentifiersAreDroppedAndValidOnesSurvive() {
        UUID fabricated = UUID.randomUUID();
        when(aiDraftPort.generateRecommendationDraft(any(AiDraftRequest.class)))
                .thenReturn(new AiDraftResult(
                        List.of(
                                new AiRecommendationDraft(fabricated.toString(), "invented dish"),
                                new AiRecommendationDraft(phoBo.menuItemId().toString(), "warm bowl")),
                        "Two picks", 10, 5));

        AiGenerationResult result = service.generate(request(intent(false), List.of(phoBo, phoGa)));

        assertThat(result.fallbackFired()).isFalse();
        assertThat(result.chosen())
                .extracting(choice -> choice.menuItemId())
                .containsExactly(phoBo.menuItemId());
    }

    @Test
    void duplicateIdentifiersAreRemoved() {
        when(aiDraftPort.generateRecommendationDraft(any(AiDraftRequest.class)))
                .thenReturn(new AiDraftResult(
                        List.of(
                                new AiRecommendationDraft(phoBo.menuItemId().toString(), "first"),
                                new AiRecommendationDraft(phoBo.menuItemId().toString(), "second")),
                        "One pick", 10, 5));

        AiGenerationResult result = service.generate(request(intent(false), List.of(phoBo)));

        assertThat(result.chosen()).hasSize(1);
        assertThat(result.chosen().get(0).reason()).isEqualTo("first");
    }

    @Test
    void allFabricatedIdentifiersFallBackToTheDeterministicListWithMsg011() {
        when(aiDraftPort.generateRecommendationDraft(any(AiDraftRequest.class)))
                .thenReturn(new AiDraftResult(
                        List.of(new AiRecommendationDraft(UUID.randomUUID().toString(), "invented dish")),
                        "Made up answer", 10, 5));

        AiGenerationResult result = service.generate(request(intent(false), List.of(phoBo, phoGa)));

        assertThat(result.fallbackFired()).isTrue();
        assertThat(result.summary()).isEqualTo("Recommendation unavailable, fallback list returned.");
        assertThat(result.chosen())
                .extracting(choice -> choice.menuItemId())
                .containsExactly(phoBo.menuItemId(), phoGa.menuItemId());
        assertThat(result.promptTokens()).isEqualTo(10);
    }

    @Test
    void providerFailureFallsBackToTheDeterministicListWithMsg011() {
        when(aiDraftPort.generateRecommendationDraft(any(AiDraftRequest.class)))
                .thenThrow(new IllegalStateException("provider down"));

        AiGenerationResult result = service.generate(request(intent(false), List.of(phoBo, phoGa)));

        assertThat(result.fallbackFired()).isTrue();
        assertThat(result.summary()).isEqualTo("Recommendation unavailable, fallback list returned.");
        assertThat(result.chosen()).hasSize(2);
    }

    @Test
    void emptyModelOutputFallsBackToTheDeterministicListWithMsg011() {
        when(aiDraftPort.generateRecommendationDraft(any(AiDraftRequest.class)))
                .thenReturn(AiDraftResult.empty(0, 0));

        AiGenerationResult result = service.generate(request(intent(false), List.of(phoBo)));

        assertThat(result.fallbackFired()).isTrue();
        assertThat(result.summary()).isEqualTo("Recommendation unavailable, fallback list returned.");
        assertThat(result.chosen()).hasSize(1);
    }

    @Test
    void validAbstentionDoesNotTurnIntoFiveUnwantedDishes() {
        when(aiDraftPort.generateRecommendationDraft(any(AiDraftRequest.class)))
                .thenReturn(new AiDraftResult(List.of(), "No match", 12, 3));

        AiGenerationResult result = service.generate(request(intent(false), List.of(phoBo, phoGa)));

        assertThat(result.fallbackFired()).isFalse();
        assertThat(result.chosen()).isEmpty();
        assertThat(result.promptTokens()).isEqualTo(12);
    }

    @Test
    void offlineRehearsalKeepsCatalogResultsWithoutUsingFlash() {
        AiGenerationResult result = new AiGenerationService(aiDraftPort, false)
                .generate(request(intent(false), List.of(phoBo)));

        assertThat(result.chosen()).extracting(c -> c.menuItemId()).containsExactly(phoBo.menuItemId());
        assertThat(result.promptTokens()).isZero();
        verifyNoInteractions(aiDraftPort);
    }

    @Test
    void blankModelReasonFallsBackToTheDeterministicReason() {
        when(aiDraftPort.generateRecommendationDraft(any(AiDraftRequest.class)))
                .thenReturn(new AiDraftResult(
                        List.of(new AiRecommendationDraft(phoBo.menuItemId().toString(), "  ")),
                        "ok", 0, 0));

        AiGenerationResult result = service.generate(request(intent(false), List.of(phoBo)));

        assertThat(result.chosen().get(0).reason()).isEqualTo(phoBo.reason());
    }

    @Test
    void blankAnswerIsComposedFromDatabaseNamesOnly() {
        when(aiDraftPort.generateRecommendationDraft(any(AiDraftRequest.class)))
                .thenReturn(new AiDraftResult(
                        List.of(new AiRecommendationDraft(phoBo.menuItemId().toString(), "warm bowl")),
                        null, 0, 0));

        AiGenerationResult result = service.generate(request(intent(false), List.of(phoBo)));

        assertThat(result.summary()).isEqualTo(
                "Recommended from active internal catalog: Phở Bò @ Quán Phở Sài Gòn");
    }

    @Test
    void answerAndReasonAreTruncated() {
        String longAnswer = "x".repeat(600);
        String longReason = "y".repeat(300);
        when(aiDraftPort.generateRecommendationDraft(any(AiDraftRequest.class)))
                .thenReturn(new AiDraftResult(
                        List.of(new AiRecommendationDraft(phoBo.menuItemId().toString(), longReason)),
                        longAnswer, 0, 0));

        AiGenerationResult result = service.generate(request(intent(false), List.of(phoBo)));

        assertThat(result.summary()).hasSize(400);
        assertThat(result.chosen().get(0).reason()).hasSize(160);
    }

    @Test
    void nearbyQueryIsAnsweredDeterministicallyWithoutCallingTheModel() {
        AiGenerationResult result = service.generate(request(intent(true), List.of(phoBo)));

        assertThat(result.summary()).isEqualTo(
                "Nearby open restaurants by straight-line distance include Quán Phở Sài Gòn (2.00 km)");
        assertThat(result.fallbackFired()).isFalse();
        verifyNoInteractions(aiDraftPort);
    }

    @Test
    void emptyCandidateSetIsAnsweredHonestlyWithoutCallingTheModel() {
        AiGenerationResult result = service.generate(request(intent(false), List.of()));

        assertThat(result.summary()).isEqualTo(
                "No matching menu items were found within active restaurants and shipping distance.");
        assertThat(result.chosen()).isEmpty();
        assertThat(result.fallbackFired()).isFalse();
        verifyNoInteractions(aiDraftPort);
    }

    @Test
    void systemInstructionAlwaysForbidsAssertingAllergySafety() {
        when(aiDraftPort.generateRecommendationDraft(any(AiDraftRequest.class)))
                .thenReturn(new AiDraftResult(
                        List.of(new AiRecommendationDraft(phoBo.menuItemId().toString(), "ok")),
                        "ok", 0, 0));

        service.generate(request(intent(false), List.of(phoBo)));

        ArgumentCaptor<AiDraftRequest> captor = ArgumentCaptor.forClass(AiDraftRequest.class);
        verify(aiDraftPort).generateRecommendationDraft(captor.capture());
        assertThat(captor.getValue().systemInstruction())
                .contains("Never claim that a dish is safe for an allergy")
                .contains("Only restate allergen data given in the candidate rows")
                .contains("never assert safety");
    }

    @Test
    void allergenConstraintIsDeclaredToTheModelWithTheExcludedLabels() {
        AiRecommendationItemView item = recommendation("Phở Bò", "Quán Phở Sài Gòn", "65000", "2.00");
        AiGenerationRequest request = new AiGenerationRequest(
                "di ung dau phong", "none", "not available", List.of(item), intent(false),
                new BigDecimal("15"), Set.of("peanut", "peanuts"));
        when(aiDraftPort.generateRecommendationDraft(any(AiDraftRequest.class)))
                .thenReturn(new AiDraftResult(
                        List.of(new AiRecommendationDraft(item.menuItemId().toString(), "ok")),
                        "ok", 0, 0));

        service.generate(request);

        ArgumentCaptor<AiDraftRequest> captor = ArgumentCaptor.forClass(AiDraftRequest.class);
        verify(aiDraftPort).generateRecommendationDraft(captor.capture());
        AiDraftRequest sent = captor.getValue();
        assertThat(sent.systemInstruction())
                .contains("ACTIVE ALLERGEN CONSTRAINT")
                .contains("peanut")
                .contains("peanuts")
                .contains("Never call any candidate safe");
        assertThat(sent.candidates()).hasSize(1);
    }

    private AiGenerationRequest request(RecommendationIntent intent, List<AiRecommendationItemView> recommendations) {
        return new AiGenerationRequest("pho for lunch", "none", "not available", recommendations, intent,
                new BigDecimal("15"));
    }

    private RecommendationIntent intent(boolean nearby) {
        return new RecommendationIntent(nearby, false, false, false, Set.of(), Set.of(), null,
                MealTypePreference.ANY, null, null, null, null);
    }

    private AiRecommendationItemView recommendation(String name, String restaurant, String price, String distanceKm) {
        return new AiRecommendationItemView(
                UUID.randomUUID(),
                name,
                UUID.randomUUID(),
                restaurant,
                new BigDecimal(price),
                new BigDecimal(distanceKm),
                new BigDecimal("4.50"),
                "nearby",
                "https://cdn.foodya.test/" + name + ".jpg");
    }
}
