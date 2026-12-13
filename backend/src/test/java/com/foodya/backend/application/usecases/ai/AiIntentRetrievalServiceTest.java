package com.foodya.backend.application.usecases.ai;

import com.foodya.backend.application.dto.AiCatalogSearchQuery;
import com.foodya.backend.application.dto.AiCatalogVectorHit;
import com.foodya.backend.application.dto.AiRecommendationItemView;
import com.foodya.backend.application.dto.AiRetrievalQuery;
import com.foodya.backend.application.dto.AiRetrievalResult;
import com.foodya.backend.application.dto.RecommendationIntent;
import com.foodya.backend.application.ports.out.AiCatalogVectorPort;
import com.foodya.backend.application.ports.out.AiEmbeddingPort;
import com.foodya.backend.application.ports.out.AiEmbeddingTaskType;
import com.foodya.backend.application.ports.out.GeoPort;
import com.foodya.backend.application.ports.out.MenuItemPort;
import com.foodya.backend.application.ports.out.RestaurantPort;
import com.foodya.backend.application.ports.out.SystemParameterPort;
import com.foodya.backend.application.usecases.WeatherCacheService;
import com.foodya.backend.domain.entities.MenuItem;
import com.foodya.backend.domain.entities.Restaurant;
import com.foodya.backend.domain.value_objects.AllergenConstraint;
import com.foodya.backend.domain.value_objects.MenuItemMetadata;
import com.foodya.backend.domain.value_objects.RestaurantStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AiIntentRetrievalServiceTest {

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
                aiCatalogVectorPort);

        when(menuItemPort.findByActiveTrueAndDeletedAtIsNullAndNameContainingIgnoreCase(anyString()))
                .thenReturn(List.of());
        when(systemParameterPort.findById(anyString())).thenReturn(Optional.empty());
        when(aiCatalogVectorPort.isReady()).thenReturn(false);
    }

    @Test
    void budgetIntentKeepsOnlyItemsInsideTheBudget() {
        Restaurant restaurant = activeRestaurant("Budget Kitchen", "10.7700000", "106.7000000");
        MenuItem cheap = availableItem(restaurant, "Com Ga 45k", "45000");
        MenuItem pricey = availableItem(restaurant, "Steak Premium 150k", "150000");
        givenActiveCatalog(restaurant, cheap, pricey);

        String prompt = "toi muon mon tam 50k do lai";
        RecommendationIntent intent = service.parseIntent(prompt);
        AiRetrievalResult result = service.retrieve(new AiRetrievalQuery(prompt, "none", intent, null, null));

        assertThat(intent.maxPrice()).isNotNull();
        assertThat(result.recommendations())
                .extracting(AiRecommendationItemView::menuItemName)
                .containsExactly("Com Ga 45k");
    }

    @Test
    void nonSpicyIntentExcludesSpicyItems() {
        Restaurant restaurant = activeRestaurant("Hue Kitchen", "10.7700000", "106.7000000");
        MenuItem spicy = availableItem(restaurant, "Bun Bo Hue cay", "70000");
        MenuItem mild = availableItem(restaurant, "Pho Ga Thanh Dam", "65000");
        givenActiveCatalog(restaurant, spicy, mild);

        String prompt = "toi muon mon khong cay";
        RecommendationIntent intent = service.parseIntent(prompt);
        AiRetrievalResult result = service.retrieve(new AiRetrievalQuery(prompt, "none", intent, null, null));

        assertThat(intent.requireNotSpicy()).isTrue();
        assertThat(result.recommendations())
                .extracting(AiRecommendationItemView::menuItemName)
                .containsExactly("Pho Ga Thanh Dam");
    }

    @Test
    void locationOutsideTheDeliveryRadiusIsExcluded() {
        Restaurant near = activeRestaurant("Near Pho", "10.7700000", "106.7000000");
        Restaurant far = activeRestaurant("Far Noodles", "11.0200000", "107.0200000");
        MenuItem nearItem = availableItem(near, "Pho Gan Day", "65000");
        MenuItem farItem = availableItem(far, "Pho Xa", "70000");
        givenActiveCatalog(near, nearItem, far, farItem);
        when(geoPort.haversineKm(anyDouble(), anyDouble(), anyDouble(), anyDouble()))
                .thenAnswer(invocation -> {
                    double lat = invocation.getArgument(2);
                    return lat > 11 ? new BigDecimal("40.00") : new BigDecimal("2.00");
                });
        when(weatherCacheService.getWeatherForLocation(anyDouble(), anyDouble()))
                .thenThrow(new IllegalStateException("weather offline"));

        String prompt = "Nha hang nao gan day";
        RecommendationIntent intent = service.parseIntent(prompt);
        AiRetrievalResult result = service.retrieve(
                new AiRetrievalQuery(prompt, "none", intent, new BigDecimal("10.77"), new BigDecimal("106.70")));

        assertThat(intent.nearbyRestaurantQuery()).isTrue();
        assertThat(result.recommendations())
                .extracting(AiRecommendationItemView::menuItemName)
                .containsExactly("Pho Gan Day");
        assertThat(result.recommendations().get(0).distanceKm()).isEqualByComparingTo("2.00");
    }

    @Test
    void vectorSimilarityReordersCandidatesWithoutTouchingTheCatalogIndex() {
        Restaurant restaurant = activeRestaurant("Vector Kitchen", "10.7700000", "106.7000000");
        MenuItem first = availableItem(restaurant, "Com Tam", "45000");
        MenuItem second = availableItem(restaurant, "Banh Xeo", "50000");
        givenActiveCatalog(restaurant, first, second);
        when(aiCatalogVectorPort.isReady()).thenReturn(true);
        when(aiEmbeddingPort.embedText(anyString(), org.mockito.ArgumentMatchers.any())).thenReturn(List.of(1.0));
        when(aiCatalogVectorPort.search(org.mockito.ArgumentMatchers.any(AiCatalogSearchQuery.class)))
                .thenReturn(List.of(
                        new AiCatalogVectorHit(second.getId(), restaurant.getId(), "chunk", 0.95),
                        new AiCatalogVectorHit(first.getId(), restaurant.getId(), "chunk", 0.10)));

        String prompt = "an gi do";
        RecommendationIntent intent = service.parseIntent(prompt);
        AiRetrievalResult result = service.retrieve(new AiRetrievalQuery(prompt, "none", intent, null, null));

        assertThat(result.recommendations())
                .extracting(AiRecommendationItemView::menuItemName)
                .containsExactly("Banh Xeo", "Com Tam");
    }

    @Test
    void vectorSearchCarriesTheIntentFiltersOnTheRetrievalQuery() {
        Restaurant restaurant = activeRestaurant("Vector Kitchen", "10.7700000", "106.7000000");
        MenuItem first = availableItem(restaurant, "Com Tam", "45000");
        MenuItem second = availableItem(restaurant, "Banh Xeo", "50000");
        givenActiveCatalog(restaurant, first, second);
        when(aiCatalogVectorPort.isReady()).thenReturn(true);
        when(geoPort.h3KRingRes9(anyDouble(), anyDouble(), anyDouble())).thenReturn(java.util.Set.of("cell-a"));
        when(geoPort.haversineKm(anyDouble(), anyDouble(), anyDouble(), anyDouble()))
                .thenReturn(new BigDecimal("2.00"));
        when(aiEmbeddingPort.embedText(anyString(), org.mockito.ArgumentMatchers.eq(AiEmbeddingTaskType.QUERY)))
                .thenReturn(List.of(1.0));
        when(aiCatalogVectorPort.search(org.mockito.ArgumentMatchers.any(AiCatalogSearchQuery.class)))
                .thenReturn(List.of());

        String prompt = "an gi do duoi 50k rating tu 4.0";
        RecommendationIntent intent = service.parseIntent(prompt);
        service.retrieve(new AiRetrievalQuery(prompt, "none", intent, new BigDecimal("10.77"), new BigDecimal("106.70")));

        org.mockito.ArgumentCaptor<AiCatalogSearchQuery> captor =
                org.mockito.ArgumentCaptor.forClass(AiCatalogSearchQuery.class);
        org.mockito.Mockito.verify(aiCatalogVectorPort).search(captor.capture());
        AiCatalogSearchQuery query = captor.getValue();
        assertThat(query.limit()).isEqualTo(40);
        assertThat(query.activeOnly()).isTrue();
        assertThat(query.approvedOnly()).isTrue();
        assertThat(query.maxPrice()).isNotNull();
        assertThat(query.minRating()).isNotNull();
        assertThat(query.embedding()).containsExactly(1.0);
        // delivery radius cells are derived from the customer location
        assertThat(query.h3Cells()).isNotEmpty();
    }

    @Test
    void peanutAllergyExcludesItemsListingPeanutsUnknownOrNoData() {
        Restaurant restaurant = activeRestaurant("Allergy Kitchen", "10.7700000", "106.7000000");
        MenuItem listsPeanuts = availableItem(restaurant, "Pad Thai", "60000",
                metadata("peanut"));
        MenuItem unknown = availableItem(restaurant, "House Special", "60000",
                metadata("unknown"));
        MenuItem noData = availableItem(restaurant, "Mystery Dish", "60000", null);
        MenuItem safe = availableItem(restaurant, "Steamed Rice", "20000",
                metadata("gluten"));
        givenActiveCatalog(restaurant, listsPeanuts, unknown, noData, safe);

        String prompt = "toi di ung dau phong";
        Set<String> allergens = AllergenConstraint.detect(prompt);
        RecommendationIntent intent = service.parseIntent(prompt);
        AiRetrievalResult result = service.retrieve(
                new AiRetrievalQuery(prompt, "none", intent, null, null, allergens));

        assertThat(allergens).isNotEmpty();
        assertThat(result.recommendations())
                .extracting(AiRecommendationItemView::menuItemName)
                .containsExactly("Steamed Rice");
    }

    @Test
    void vectorSearchCarriesTheAllergenConstraintIntoTheDatabaseQuery() {
        Restaurant restaurant = activeRestaurant("Allergy Vector Kitchen", "10.7700000", "106.7000000");
        MenuItem item = availableItem(restaurant, "Pad Thai", "60000", metadata("peanut"));
        givenActiveCatalog(restaurant, item);
        when(aiCatalogVectorPort.isReady()).thenReturn(true);
        when(aiEmbeddingPort.embedText(anyString(), org.mockito.ArgumentMatchers.eq(AiEmbeddingTaskType.QUERY)))
                .thenReturn(List.of(1.0));
        when(aiCatalogVectorPort.search(org.mockito.ArgumentMatchers.any(AiCatalogSearchQuery.class)))
                .thenReturn(List.of());

        String prompt = "di ung dau phong";
        Set<String> allergens = AllergenConstraint.detect(prompt);
        RecommendationIntent intent = service.parseIntent(prompt);
        service.retrieve(new AiRetrievalQuery(prompt, "none", intent, null, null, allergens));

        org.mockito.ArgumentCaptor<AiCatalogSearchQuery> captor =
                org.mockito.ArgumentCaptor.forClass(AiCatalogSearchQuery.class);
        org.mockito.Mockito.verify(aiCatalogVectorPort).search(captor.capture());
        assertThat(captor.getValue().excludedAllergens()).contains("peanut", "peanuts");
    }

    @Test
    void allergenConstraintIsExposedAsNonRelaxable() {
        String prompt = "di ung dau phong";
        AiRetrievalQuery query = new AiRetrievalQuery(prompt, "none", service.parseIntent(prompt),
                null, null, AllergenConstraint.detect(prompt));

        assertThat(query.nonRelaxableConstraints()).contains("peanut", "peanuts");
    }

    @Test
    void queryEmbeddingUsesTheCurrentTurnWithoutConversationHistory() {
        Restaurant restaurant = activeRestaurant("Vector Kitchen", "10.7700000", "106.7000000");
        MenuItem first = availableItem(restaurant, "Com Tam", "45000");
        givenActiveCatalog(restaurant, first);
        when(aiCatalogVectorPort.isReady()).thenReturn(true);
        when(aiEmbeddingPort.embedText(anyString(), org.mockito.ArgumentMatchers.eq(AiEmbeddingTaskType.QUERY)))
                .thenReturn(List.of(1.0));
        when(aiCatalogVectorPort.search(org.mockito.ArgumentMatchers.any(AiCatalogSearchQuery.class)))
                .thenReturn(List.of());

        String prompt = "mon nao re";
        RecommendationIntent intent = service.parseIntent(prompt);
        service.retrieve(new AiRetrievalQuery(prompt, "Q: old turn | A: old answer", intent, null, null));

        org.mockito.ArgumentCaptor<String> textCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(aiEmbeddingPort).embedText(textCaptor.capture(),
                org.mockito.ArgumentMatchers.eq(AiEmbeddingTaskType.QUERY));
        assertThat(textCaptor.getValue()).isEqualTo(prompt);
        assertThat(textCaptor.getValue()).doesNotContain("old turn");
    }

    private void givenActiveCatalog(Object... entries) {
        List<Restaurant> restaurants = new java.util.ArrayList<>();
        List<MenuItem> items = new java.util.ArrayList<>();
        for (Object entry : entries) {
            if (entry instanceof Restaurant restaurant) {
                restaurants.add(restaurant);
            } else {
                items.add((MenuItem) entry);
            }
        }
        when(restaurantPort.findAll()).thenReturn(restaurants);
        when(menuItemPort.findByActiveTrueAndAvailableTrueAndDeletedAtIsNull()).thenReturn(items);
    }

    private Restaurant activeRestaurant(String name, String lat, String lng) {
        Restaurant restaurant = new Restaurant();
        restaurant.setId(UUID.randomUUID());
        restaurant.setName(name);
        restaurant.setCuisineType("Vietnamese");
        restaurant.setLatitude(new BigDecimal(lat));
        restaurant.setLongitude(new BigDecimal(lng));
        restaurant.setAvgRating(new BigDecimal("4.5"));
        restaurant.setStatus(RestaurantStatus.ACTIVE);
        restaurant.setOpen(true);
        return restaurant;
    }

    private MenuItem availableItem(Restaurant restaurant, String name, String price) {
        return availableItem(restaurant, name, price, null);
    }

    private MenuItem availableItem(Restaurant restaurant, String name, String price, MenuItemMetadata metadata) {
        MenuItem item = new MenuItem();
        item.setId(UUID.randomUUID());
        item.setRestaurantId(restaurant.getId());
        item.setName(name);
        item.setDescription(name + " description");
        item.setPrice(new BigDecimal(price));
        item.setActive(true);
        item.setAvailable(true);
        item.setMetadata(metadata);
        return item;
    }

    private MenuItemMetadata metadata(String... allergens) {
        MenuItemMetadata metadata = new MenuItemMetadata();
        metadata.setAllergens(List.of(allergens));
        return metadata;
    }
}
