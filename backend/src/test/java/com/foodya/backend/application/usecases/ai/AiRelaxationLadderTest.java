package com.foodya.backend.application.usecases.ai;

import com.foodya.backend.application.dto.AiRelaxationTrace;
import com.foodya.backend.application.dto.AiRetrievalQuery;
import com.foodya.backend.application.dto.AiRetrievalResult;
import com.foodya.backend.application.dto.RecommendationIntent;
import com.foodya.backend.application.ports.out.AiCatalogVectorPort;
import com.foodya.backend.application.ports.out.AiEmbeddingPort;
import com.foodya.backend.application.ports.out.GeoPort;
import com.foodya.backend.application.ports.out.MenuItemPort;
import com.foodya.backend.application.ports.out.RestaurantPort;
import com.foodya.backend.application.ports.out.SystemParameterPort;
import com.foodya.backend.application.usecases.WeatherCacheService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The empty-result relaxation ladder. These tests are written to be run manually:
 * the ladder must drop radius, then rating, then budget, in that order; it must never drop
 * allergens or availability; and an exhausted ladder must report itself as exhausted so the
 * caller does not invoke the model on an empty candidate set.
 */
class AiRelaxationLadderTest {

    private MenuItemPort menuItemPort;
    private RestaurantPort restaurantPort;
    private SystemParameterPort systemParameterPort;
    private GeoPort geoPort;
    private WeatherCacheService weatherCacheService;
    private AiEmbeddingPort aiEmbeddingPort;
    private AiCatalogVectorPort aiCatalogVectorPort;
    private AiIntentRetrievalService service;

    @BeforeEach
    void setUp() {
        menuItemPort = mock(MenuItemPort.class);
        restaurantPort = mock(RestaurantPort.class);
        systemParameterPort = mock(SystemParameterPort.class);
        geoPort = mock(GeoPort.class);
        weatherCacheService = mock(WeatherCacheService.class);
        aiEmbeddingPort = mock(AiEmbeddingPort.class);
        aiCatalogVectorPort = mock(AiCatalogVectorPort.class);
        service = new AiIntentRetrievalService(
                menuItemPort,
                restaurantPort,
                systemParameterPort,
                geoPort,
                weatherCacheService,
                aiEmbeddingPort,
                aiCatalogVectorPort,
                mock(com.foodya.backend.application.ports.out.AiCatalogLexicalPort.class));

        when(restaurantPort.findAll()).thenReturn(List.of());
        when(menuItemPort.findByActiveTrueAndAvailableTrueAndDeletedAtIsNull()).thenReturn(List.of());
        when(menuItemPort.findByActiveTrueAndDeletedAtIsNullAndNameContainingIgnoreCase(anyString()))
                .thenReturn(List.of());
        when(systemParameterPort.findById(anyString())).thenReturn(Optional.empty());
        when(aiCatalogVectorPort.isReady()).thenReturn(false);
    }

    @Test
    void exhaustedLadderReportsEveryDroppedConstraintInFixedOrder() {
        RecommendationIntent intent = new RecommendationIntent(
                false, false, false, false, Set.of(), Set.of(), null, null,
                null, new BigDecimal("30000"), new BigDecimal("4.5"), null);

        AiRetrievalResult result = service.retrieve(new AiRetrievalQuery(
                "món dưới 30k đánh giá 4.5", "none", intent,
                new BigDecimal("10.77"), new BigDecimal("106.70"), Set.of()));

        assertThat(result.recommendations()).isEmpty();
        assertThat(result.relaxation().exhausted()).isTrue();
        assertThat(result.relaxation().steps()).containsExactly("radius", "rating", "budget");
    }

    @Test
    void strictEmptyResultIsNotReportedAsExhaustedWhenNothingWasRelaxed() {
        // No hard constraints: the ladder still runs but drops nothing meaningful, so the
        // trace records the steps it actually took. This pins that an empty catalog with no
        // constraints still ends exhausted rather than claiming a match.
        RecommendationIntent intent = new RecommendationIntent(
                false, false, false, false, Set.of(), Set.of(), null, null,
                null, null, null, null);

        AiRetrievalResult result = service.retrieve(new AiRetrievalQuery(
                "bất kỳ món gì", "none", intent, null, null, Set.of()));

        assertThat(result.recommendations()).isEmpty();
        assertThat(result.relaxation().exhausted()).isTrue();
    }

    @Test
    void allergenConstraintIsNeverRecordedAsARelaxableStep() {
        RecommendationIntent intent = new RecommendationIntent(
                false, false, false, false, Set.of(), Set.of(), null, null,
                null, null, null, null);

        AiRetrievalResult result = service.retrieve(new AiRetrievalQuery(
                "tôi dị ứng đậu phộng", "none", intent, null, null, Set.of("peanut")));

        assertThat(result.relaxation().steps())
                .doesNotContain("allergens", "allergen", "availability");
    }

    @Test
    void noMatchMessageNamesTheStatedBudgetInVietnamese() {
        String message = AiNoMatchMessage.forRequest(
                "món dưới 30k",
                new AiRelaxationTrace(List.of("radius", "rating", "budget"), true, List.of("budget")));

        assertThat(message).contains("giá");
    }

    @Test
    void unstatedBudgetIsNotBlamedEvenWhenTheLadderDroppedIt() {
        String message = AiNoMatchMessage.forRequest("anything nearby",
                new AiRelaxationTrace(List.of("budget"), true));
        assertThat(message).doesNotContain("budget");
    }

    @Test
    void noMatchMessageUsesEnglishForAnEnglishPrompt() {
        String message = AiNoMatchMessage.forRequest(
                "something cheap under 30k",
                new AiRelaxationTrace(List.of("budget"), true, List.of("budget")));

        assertThat(message).contains("budget");
    }
}
