package com.foodya.backend.application.usecases.ai;

import com.foodya.backend.application.dto.AiGenerationRequest;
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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AiGenerationServiceTest {

    private AiDraftPort aiDraftPort;
    private AiGenerationService service;

    @BeforeEach
    void setUp() {
        aiDraftPort = mock(AiDraftPort.class);
        service = new AiGenerationService(aiDraftPort);
    }

    @Test
    void nearbyQuerySummarisesRestaurantsWithinRange() {
        AiRecommendationItemView item = recommendation("Pho Bo", "Pho Chef", "2.00");
        AiGenerationRequest request = request(intent(true), List.of(item));

        String summary = service.generateSummary(request);

        assertThat(summary).isEqualTo("Nearby restaurants within delivery range: Pho Chef (2.00 km)");
    }

    @Test
    void draftTextIsPreferredAndWhitespaceNormalised() {
        when(aiDraftPort.generateRecommendationDraft(anyString()))
                .thenReturn("  Pho Bo   is a great   choice \n for today ");
        AiGenerationRequest request = request(intent(false),
                List.of(recommendation("Pho Bo", "Pho Chef", "2.00")));

        String summary = service.generateSummary(request);

        assertThat(summary).isEqualTo("Pho Bo is a great choice for today");
    }

    @Test
    void providerFailureFallsBackToCatalogListing() {
        when(aiDraftPort.generateRecommendationDraft(anyString()))
                .thenThrow(new IllegalStateException("provider down"));
        AiGenerationRequest request = request(intent(false),
                List.of(recommendation("Pho Bo", "Pho Chef", "2.00")));

        String summary = service.generateSummary(request);

        assertThat(summary).isEqualTo("Recommended from active internal catalog: Pho Bo @ Pho Chef");
    }

    @Test
    void emptyRecommendationsProduceNoMatchMessageEvenWhenDraftIsBlank() {
        AiGenerationRequest request = request(intent(false), List.of());

        String summary = service.generateSummary(request);

        assertThat(summary).isEqualTo(
                "No matching menu items were found within active restaurants and shipping distance.");
    }

    @Test
    void draftPromptCarriesPromptIntentWeatherCandidatesAndHistory() {
        when(aiDraftPort.generateRecommendationDraft(anyString())).thenReturn("ok");
        AiGenerationRequest request = new AiGenerationRequest(
                "pho for lunch",
                "Q: earlier | A: answer",
                "Rain (Slight rain), temp=24.0C",
                List.of(recommendation("Pho Bo", "Pho Chef", "2.00")),
                intent(false),
                new BigDecimal("15"));

        service.generateSummary(request);

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiDraftPort).generateRecommendationDraft(promptCaptor.capture());
        String composedPrompt = promptCaptor.getValue();
        assertThat(composedPrompt)
                .contains("User request: pho for lunch")
                .contains("Recent chat context: Q: earlier | A: answer")
                .contains("Weather context: Rain (Slight rain), temp=24.0C")
                .contains("Intent hints: " + intent(false))
                .contains("Max shipping distance km: 15")
                .contains("Catalog candidates: Pho Bo @ Pho Chef (distanceKm=2.00, rating=4.50)")
                .endsWith("Return plain text only, concise summary, internal catalog only.");
    }

    @Test
    void systemInstructionAlwaysForbidsAssertingAllergySafety() {
        when(aiDraftPort.generateRecommendationDraft(anyString())).thenReturn("ok");
        AiGenerationRequest request = request(intent(false),
                List.of(recommendation("Pho Bo", "Pho Chef", "2.00")));

        service.generateSummary(request);

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiDraftPort).generateRecommendationDraft(promptCaptor.capture());
        String composedPrompt = promptCaptor.getValue();
        assertThat(composedPrompt)
                .contains("Never claim or imply that a dish is safe for any allergy")
                .contains("You may only restate the allergen data");
    }

    @Test
    void allergenConstraintIsDeclaredToTheModelWithTheExcludedLabels() {
        when(aiDraftPort.generateRecommendationDraft(anyString())).thenReturn("ok");
        AiRecommendationItemView item = new AiRecommendationItemView(
                UUID.randomUUID(), "Pho Bo", UUID.randomUUID(), "Pho Chef",
                new BigDecimal("65000"), new BigDecimal("2.00"), new BigDecimal("4.50"),
                "nearby", List.of("gluten"));
        AiGenerationRequest request = new AiGenerationRequest(
                "di ung dau phong", "none", "not available", List.of(item), intent(false),
                new BigDecimal("15"), Set.of("peanut", "peanuts"));

        service.generateSummary(request);

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiDraftPort).generateRecommendationDraft(promptCaptor.capture());
        String composedPrompt = promptCaptor.getValue();
        assertThat(composedPrompt)
                .contains("Allergen constraint (hard filter, active)")
                .contains("peanut")
                .contains("peanuts")
                .contains("allergens=[gluten]");
    }

    @Test
    void itemsWithoutAllergenDataAreShownToTheModelAsUnknownNotSafe() {
        when(aiDraftPort.generateRecommendationDraft(anyString())).thenReturn("ok");
        AiGenerationRequest request = request(intent(false),
                List.of(recommendation("Mystery Dish", "Pho Chef", "2.00")));

        service.generateSummary(request);

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiDraftPort).generateRecommendationDraft(promptCaptor.capture());
        assertThat(promptCaptor.getValue()).contains("allergens=[unknown]");
    }

    private AiGenerationRequest request(RecommendationIntent intent, List<AiRecommendationItemView> recommendations) {
        return new AiGenerationRequest("pho for lunch", "none", "not available", recommendations, intent,
                new BigDecimal("15"));
    }

    private RecommendationIntent intent(boolean nearby) {
        return new RecommendationIntent(nearby, false, false, false, Set.of(), null,
                MealTypePreference.ANY, null, null, null, null);
    }

    private AiRecommendationItemView recommendation(String name, String restaurant, String distanceKm) {
        return new AiRecommendationItemView(
                UUID.randomUUID(),
                name,
                UUID.randomUUID(),
                restaurant,
                new BigDecimal("65000"),
                new BigDecimal(distanceKm),
                new BigDecimal("4.50"),
                "nearby");
    }
}
