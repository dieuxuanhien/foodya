package com.foodya.backend.application.usecases;

import com.foodya.backend.application.dto.AiRetrievalCandidate;
import com.foodya.backend.application.dto.AiRetrievalRequest;
import com.foodya.backend.application.usecases.ai.AiIntentRetrievalService;
import com.foodya.backend.domain.entities.MenuItem;
import com.foodya.backend.domain.entities.Restaurant;
import com.foodya.backend.domain.value_objects.RestaurantStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The retrieval seam is the boundary the evaluation harness measures. These tests pin that it
 * returns a ranked candidate list, that the ranking follows the shipped deterministic scorer,
 * and that the language model is never invoked.
 */
class AiRecommendationServiceRetrievalTests {

    private final UUID restaurantId = UUID.randomUUID();
    private final MenuItem phoBo = item("Phở Bò Tái", "Phở bò tái nạm gầu, nước dùng hầm xương, không cay", "65000");
    private final MenuItem phoGa = item("Phở Gà", "Phở gà ta, nước dùng trong", "62000");
    private final MenuItem pizza = item("Pizza Hải Sản", "Pizza hải sản phô mai", "150000");
    private final MenuItem comChay = item("Cơm Chay", "Cơm chay rau củ, không cay", "45000");

    private com.foodya.backend.application.ports.out.AiEmbeddingPort aiEmbeddingPort;
    private com.foodya.backend.application.ports.out.AiCatalogVectorPort aiCatalogVectorPort;
    private com.foodya.backend.application.ports.out.AiCatalogIndexPort aiCatalogIndexPort;
    private com.foodya.backend.application.ports.out.MenuItemPort menuItemPort;
    private com.foodya.backend.application.ports.out.RestaurantPort restaurantPort;
    private com.foodya.backend.application.ports.out.UserAccountPort userAccountPort;
    private com.foodya.backend.application.ports.out.AiGenerationPort aiGenerationPort;
    private com.foodya.backend.application.ports.out.WeatherContextPort weatherContextPort;
    private com.foodya.backend.application.ports.out.AiChatHistoryPort aiChatHistoryPort;
    private com.foodya.backend.application.ports.out.SystemParameterPort systemParameterPort;
    private com.foodya.backend.application.ports.out.GeoPort geoPort;
    private WeatherCacheService weatherCacheService;

    private AiRecommendationService service;

    @BeforeEach
    void setUp() {
        aiEmbeddingPort = mock(com.foodya.backend.application.ports.out.AiEmbeddingPort.class);
        aiCatalogVectorPort = mock(com.foodya.backend.application.ports.out.AiCatalogVectorPort.class);
        aiCatalogIndexPort = mock(com.foodya.backend.application.ports.out.AiCatalogIndexPort.class);
        menuItemPort = mock(com.foodya.backend.application.ports.out.MenuItemPort.class);
        restaurantPort = mock(com.foodya.backend.application.ports.out.RestaurantPort.class);
        userAccountPort = mock(com.foodya.backend.application.ports.out.UserAccountPort.class);
        aiGenerationPort = mock(com.foodya.backend.application.ports.out.AiGenerationPort.class);
        weatherContextPort = mock(com.foodya.backend.application.ports.out.WeatherContextPort.class);
        aiChatHistoryPort = mock(com.foodya.backend.application.ports.out.AiChatHistoryPort.class);
        systemParameterPort = mock(com.foodya.backend.application.ports.out.SystemParameterPort.class);
        geoPort = mock(com.foodya.backend.application.ports.out.GeoPort.class);
        weatherCacheService = mock(WeatherCacheService.class);

        when(aiCatalogVectorPort.isReady()).thenReturn(false);
        when(systemParameterPort.findById(anyString())).thenReturn(Optional.empty());
        when(restaurantPort.findAll()).thenReturn(List.of(restaurant()));
        when(menuItemPort.findByActiveTrueAndAvailableTrueAndDeletedAtIsNull())
                .thenReturn(List.of(phoBo, phoGa, pizza, comChay));
        when(menuItemPort.findByActiveTrueAndDeletedAtIsNullAndNameContainingIgnoreCase(anyString()))
                .thenReturn(List.of());

        AiIntentRetrievalService retrieval = new AiIntentRetrievalService(
                menuItemPort,
                restaurantPort,
                systemParameterPort,
                geoPort,
                weatherCacheService,
                aiEmbeddingPort,
                aiCatalogVectorPort,
                aiCatalogIndexPort);
        service = new AiRecommendationService(
                retrieval,
                aiGenerationPort,
                userAccountPort,
                aiChatHistoryPort);
    }

    @Test
    void retrieveReturnsRankedCandidatesWithoutInvokingTheLanguageModel() {
        List<AiRetrievalCandidate> candidates = service.retrieve(
                new AiRetrievalRequest("pho", null, null, null));

        assertThat(candidates).hasSizeGreaterThanOrEqualTo(2);
        assertThat(candidates.get(0).menuItemId()).isEqualTo(phoBo.getId());
        assertThat(candidates.get(0).score()).isGreaterThanOrEqualTo(candidates.get(1).score());
        assertThat(candidates)
                .allSatisfy(candidate -> assertThat(candidate.menuItemId()).isNotNull());

        verifyNoInteractions(aiGenerationPort);
    }

    @Test
    void retrieveTreatsDiacriticsAndStrippedQueriesEqually() {
        List<AiRetrievalCandidate> accented = service.retrieve(
                new AiRetrievalRequest("phở bò", null, null, null));
        List<AiRetrievalCandidate> stripped = service.retrieve(
                new AiRetrievalRequest("pho bo", null, null, null));

        assertThat(ids(accented)).isEqualTo(ids(stripped));
    }

    @Test
    void retrieveAppliesBudgetIntentToTheRanking() {
        List<AiRetrievalCandidate> candidates = service.retrieve(
                new AiRetrievalRequest("toi muon mon duoi 50k", null, null, null));

        assertThat(candidates.get(0).menuItemId()).isEqualTo(comChay.getId());
        assertThat(ids(candidates)).doesNotContain(pizza.getId());
    }

    @Test
    void retrieveAppliesProteinIntentToTheCandidateSet() {
        List<AiRetrievalCandidate> candidates = service.retrieve(
                new AiRetrievalRequest("pho bo", null, null, null));

        assertThat(ids(candidates)).containsExactly(phoBo.getId());
    }

    @Test
    void retrieveReturnsEmptyListWhenTheCatalogIsEmpty() {
        when(menuItemPort.findByActiveTrueAndAvailableTrueAndDeletedAtIsNull()).thenReturn(List.of());

        List<AiRetrievalCandidate> candidates = service.retrieve(
                new AiRetrievalRequest("bat ky mon gi", null, null, null));

        assertThat(candidates).isEmpty();
    }

    private static List<UUID> ids(List<AiRetrievalCandidate> candidates) {
        return candidates.stream().map(AiRetrievalCandidate::menuItemId).toList();
    }

    private Restaurant restaurant() {
        Restaurant restaurant = new Restaurant();
        restaurant.setId(restaurantId);
        restaurant.setName("Quán Phở Sài Gòn");
        restaurant.setCuisineType("Vietnamese");
        restaurant.setStatus(RestaurantStatus.ACTIVE);
        restaurant.setOpen(true);
        restaurant.setAvgRating(new BigDecimal("4.5"));
        restaurant.setLatitude(new BigDecimal("10.77"));
        restaurant.setLongitude(new BigDecimal("106.70"));
        restaurant.setMaxDeliveryKm(new BigDecimal("10.0"));
        return restaurant;
    }

    private MenuItem item(String name, String description, String price) {
        MenuItem item = new MenuItem();
        item.setId(UUID.randomUUID());
        item.setRestaurantId(restaurantId);
        item.setName(name);
        item.setDescription(description);
        item.setPrice(new BigDecimal(price));
        item.setActive(true);
        item.setAvailable(true);
        return item;
    }
}
