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
import static org.mockito.ArgumentMatchers.any;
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
    private com.foodya.backend.application.ports.out.AiCatalogLexicalPort aiCatalogLexicalPort;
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
        aiCatalogLexicalPort = mock(com.foodya.backend.application.ports.out.AiCatalogLexicalPort.class);
        service = new AiIntentRetrievalService(
                menuItemPort,
                restaurantPort,
                systemParameterPort,
                geoPort,
                weatherCacheService,
                aiEmbeddingPort,
                aiCatalogVectorPort,
                aiCatalogLexicalPort);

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
        givenActiveCatalog(restaurant, item, availableItem(restaurant, "Steamed Rice", "20000", metadata("gluten")));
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
        org.mockito.Mockito.verify(aiCatalogVectorPort, org.mockito.Mockito.atLeastOnce()).search(captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(query ->
                assertThat(query.excludedAllergens()).contains("peanut", "peanuts"));
    }

    @Test
    void allItemsFailingAllergenChecksStopsBeforeEmbedding() {
        Restaurant shop = activeRestaurant("Allergy Kitchen", "10.77", "106.70");
        givenActiveCatalog(shop, availableItem(shop, "Pad Thai", "60000", metadata("peanut")),
                availableItem(shop, "Mystery Dish", "60000", null));
        String prompt = "di ung dau phong";
        var query = new AiRetrievalQuery(prompt, "none", service.parseIntent(prompt),
                null, null, AllergenConstraint.detect(prompt));
        assertThat(service.retrieve(query).recommendations()).isEmpty();
        org.mockito.Mockito.verifyNoInteractions(aiEmbeddingPort, aiCatalogVectorPort);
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

    @Test
    void diacriticStrippedNameMatchesAccentedDishThroughTheLexicalPath() {
        Restaurant restaurant = activeRestaurant("Vector Kitchen", "10.7700000", "106.7000000");
        MenuItem phoBo = availableItem(restaurant, "Phở Bò Tái", "65000");
        givenActiveCatalog(restaurant, phoBo);
        when(aiCatalogVectorPort.isReady()).thenReturn(true);
        when(aiEmbeddingPort.embedText(anyString(), org.mockito.ArgumentMatchers.eq(AiEmbeddingTaskType.QUERY)))
                .thenReturn(List.of(1.0));
        when(aiCatalogVectorPort.search(org.mockito.ArgumentMatchers.any(AiCatalogSearchQuery.class)))
                .thenReturn(List.of());
        when(aiCatalogLexicalPort.search(anyString(), org.mockito.ArgumentMatchers.any(AiCatalogSearchQuery.class)))
                .thenReturn(List.of(new com.foodya.backend.application.dto.AiCatalogLexicalHit(phoBo.getId(), 0.8)));
        enableHybridSearch();

        String prompt = "pho bo tai";
        RecommendationIntent intent = service.parseIntent(prompt);
        AiRetrievalResult result = service.retrieve(new AiRetrievalQuery(prompt, "none", intent, null, null));

        assertThat(result.recommendations())
                .extracting(AiRecommendationItemView::menuItemName)
                .containsExactly("Phở Bò Tái");
    }

    @Test
    void hybridSearchOffNeverQueriesTheLexicalPath() {
        Restaurant restaurant = activeRestaurant("Vector Kitchen", "10.7700000", "106.7000000");
        MenuItem first = availableItem(restaurant, "Com Tam", "45000");
        givenActiveCatalog(restaurant, first);
        when(aiCatalogVectorPort.isReady()).thenReturn(true);
        when(aiEmbeddingPort.embedText(anyString(), org.mockito.ArgumentMatchers.eq(AiEmbeddingTaskType.QUERY)))
                .thenReturn(List.of(1.0));
        when(aiCatalogVectorPort.search(org.mockito.ArgumentMatchers.any(AiCatalogSearchQuery.class)))
                .thenReturn(List.of());
        // The system parameter defaults to off, so no override is seeded here.

        String prompt = "an gi do";
        RecommendationIntent intent = service.parseIntent(prompt);
        AiRetrievalResult result = service.retrieve(new AiRetrievalQuery(prompt, "none", intent, null, null));

        org.mockito.Mockito.verify(aiCatalogLexicalPort, org.mockito.Mockito.never())
                .search(anyString(), org.mockito.ArgumentMatchers.any(AiCatalogSearchQuery.class));
        assertThat(result.recommendations()).isEmpty();
    }

    @Test
    void fusionReordersCandidatesWhenBothSignalsDisagree() {
        Restaurant restaurant = activeRestaurant("Vector Kitchen", "10.7700000", "106.7000000");
        MenuItem lexicalTop = availableItem(restaurant, "Phở Gà", "62000");
        MenuItem vectorTop = availableItem(restaurant, "Bún Bò Huế", "70000");
        givenActiveCatalog(restaurant, lexicalTop, vectorTop);
        when(aiCatalogVectorPort.isReady()).thenReturn(true);
        when(aiEmbeddingPort.embedText(anyString(), org.mockito.ArgumentMatchers.eq(AiEmbeddingTaskType.QUERY)))
                .thenReturn(List.of(1.0));
        when(aiCatalogVectorPort.search(org.mockito.ArgumentMatchers.any(AiCatalogSearchQuery.class)))
                .thenReturn(List.of(
                        new AiCatalogVectorHit(vectorTop.getId(), restaurant.getId(), "chunk", 0.90),
                        new AiCatalogVectorHit(lexicalTop.getId(), restaurant.getId(), "chunk", 0.50)));
        // The lexical list ranks the other item first; fusion must let both signals count.
        when(aiCatalogLexicalPort.search(anyString(), org.mockito.ArgumentMatchers.any(AiCatalogSearchQuery.class)))
                .thenReturn(List.of(new com.foodya.backend.application.dto.AiCatalogLexicalHit(lexicalTop.getId(), 0.8)));
        enableHybridSearch();

        String prompt = "an gi do";
        RecommendationIntent intent = service.parseIntent(prompt);
        AiRetrievalResult result = service.retrieve(new AiRetrievalQuery(prompt, "none", intent, null, null));

        assertThat(result.recommendations())
                .extracting(AiRecommendationItemView::menuItemName)
                .containsExactly("Phở Gà", "Bún Bò Huế");
    }

    @Test
    void lexicalQueryCarriesTheSameFiltersAndLimitAsTheVectorQuery() {
        Restaurant restaurant = activeRestaurant("Vector Kitchen", "10.7700000", "106.7000000");
        MenuItem first = availableItem(restaurant, "Com Tam", "45000");
        givenActiveCatalog(restaurant, first);
        when(aiCatalogVectorPort.isReady()).thenReturn(true);
        when(geoPort.h3KRingRes9(anyDouble(), anyDouble(), anyDouble())).thenReturn(java.util.Set.of("cell-a"));
        when(geoPort.haversineKm(anyDouble(), anyDouble(), anyDouble(), anyDouble()))
                .thenReturn(new BigDecimal("2.00"));
        when(aiEmbeddingPort.embedText(anyString(), org.mockito.ArgumentMatchers.eq(AiEmbeddingTaskType.QUERY)))
                .thenReturn(List.of(1.0));
        when(aiCatalogVectorPort.search(org.mockito.ArgumentMatchers.any(AiCatalogSearchQuery.class)))
                .thenReturn(List.of());
        when(aiCatalogLexicalPort.search(anyString(), org.mockito.ArgumentMatchers.any(AiCatalogSearchQuery.class)))
                .thenReturn(List.of());
        enableHybridSearch();

        String prompt = "an gi do duoi 50k rating tu 4.0";
        RecommendationIntent intent = service.parseIntent(prompt);
        service.retrieve(new AiRetrievalQuery(prompt, "none", intent, new BigDecimal("10.77"), new BigDecimal("106.70")));

        org.mockito.ArgumentCaptor<AiCatalogSearchQuery> captor =
                org.mockito.ArgumentCaptor.forClass(AiCatalogSearchQuery.class);
        org.mockito.Mockito.verify(aiCatalogLexicalPort)
                .search(org.mockito.ArgumentMatchers.anyString(), captor.capture());
        AiCatalogSearchQuery query = captor.getValue();
        assertThat(query.limit()).isEqualTo(40);
        assertThat(query.activeOnly()).isTrue();
        assertThat(query.approvedOnly()).isTrue();
        assertThat(query.maxPrice()).isNotNull();
        assertThat(query.minRating()).isNotNull();
        assertThat(query.h3Cells()).isNotEmpty();
    }

    @Test
    void theFusionConstantIsReadFromTheSystemParameterWhenHybridSearchIsOn() {
        Restaurant restaurant = activeRestaurant("Vector Kitchen", "10.7700000", "106.7000000");
        MenuItem first = availableItem(restaurant, "Com Tam", "45000");
        givenActiveCatalog(restaurant, first);
        when(aiCatalogVectorPort.isReady()).thenReturn(true);
        when(aiEmbeddingPort.embedText(anyString(), org.mockito.ArgumentMatchers.eq(AiEmbeddingTaskType.QUERY)))
                .thenReturn(List.of(1.0));
        when(aiCatalogVectorPort.search(org.mockito.ArgumentMatchers.any(AiCatalogSearchQuery.class)))
                .thenReturn(List.of(new AiCatalogVectorHit(first.getId(), restaurant.getId(), "chunk", 0.9)));
        enableHybridSearch();
        when(systemParameterPort.findById("ai.retrieval.fusion_constant"))
                .thenReturn(Optional.of(parameter("ai.retrieval.fusion_constant", "NUMBER", "1")));

        String prompt = "an gi do";
        RecommendationIntent intent = service.parseIntent(prompt);
        AiRetrievalResult result = service.retrieve(new AiRetrievalQuery(prompt, "none", intent, null, null));

        // Configuration contract: the runtime parameter key is looked up, and a valid value
        // does not disturb retrieval.
        org.mockito.Mockito.verify(systemParameterPort).findById("ai.retrieval.fusion_constant");
        assertThat(result.recommendations())
                .extracting(AiRecommendationItemView::menuItemName)
                .containsExactly("Com Tam");
    }

    @Test
    void deliveryLimitUsesBothTheShopAndPlatformEvenWhenNoOtherShopMatches() {
        Restaurant shop = activeRestaurant("Limited", "10.77", "106.70");
        shop.setMaxDeliveryKm(new BigDecimal("4.5"));
        givenActiveCatalog(shop, availableItem(shop, "Phở Bò", "60000"));
        when(geoPort.haversineKm(anyDouble(), anyDouble(), anyDouble(), anyDouble()))
                .thenReturn(new BigDecimal("5"), new BigDecimal("1200"));
        String prompt = "Quán phở giao được tới đây";
        AiRetrievalQuery q = new AiRetrievalQuery(prompt, "none", service.parseIntent(prompt),
                new BigDecimal("10.78"), new BigDecimal("106.70"));
        assertThat(service.retrieve(q).recommendations()).isEmpty();
        shop.setMaxDeliveryKm(new BigDecimal("2000"));
        assertThat(service.retrieve(q).recommendations()).isEmpty();
        org.mockito.Mockito.verifyNoInteractions(aiEmbeddingPort);
    }

    @Test
    void comparesWithExplicitPreviousChoiceAndRejectsMissingPositionsWithoutEmbedding() {
        Restaurant shop = activeRestaurant("Open", "10.77", "106.70");
        MenuItem first = availableItem(shop, "Phở tái", "40000");
        MenuItem second = availableItem(shop, "Phở bò", "70000");
        MenuItem other = availableItem(shop, "Phở gà", "65000");
        givenActiveCatalog(shop, first, second, other);
        var previous = new com.foodya.backend.application.dto.AiPreviousTurn(
                "phở", List.of(first.getId(), second.getId()));
        for (String prompt : List.of("Cho món rẻ hơn món thứ hai", "rẻ hơn món số 2")) {
            var result = service.retrieve(new AiRetrievalQuery(prompt, "none", service.parseIntent(prompt),
                    null, null, Set.of(), 5, previous));
            assertThat(result.recommendations()).extracting(AiRecommendationItemView::menuItemId)
                    .contains(other.getId()).doesNotContain(second.getId());
        }
        String limited = "rẻ hơn món số 2, dưới 60k";
        var withinBudget = service.retrieve(new AiRetrievalQuery(limited, "none", service.parseIntent(limited),
                null, null, Set.of(), 5, previous));
        assertThat(withinBudget.recommendations()).extracting(AiRecommendationItemView::menuItemId)
                .containsExactly(first.getId());
        org.mockito.Mockito.clearInvocations(aiEmbeddingPort);
        String missing = "rẻ hơn món số 3";
        assertThat(service.retrieve(new AiRetrievalQuery(missing, "none", service.parseIntent(missing),
                null, null, java.util.Set.of(), 5, previous)).recommendations()).isEmpty();
        org.mockito.Mockito.verifyNoInteractions(aiEmbeddingPort);
    }

    @Test
    void phoIsNotCheeseAndAClosedShopIsNeverEligible() {
        Restaurant open = activeRestaurant("Open", "10.77", "106.70");
        Restaurant closed = activeRestaurant("Closed", "10.77", "106.70");
        closed.setOpen(false);
        givenActiveCatalog(open, closed, availableItem(open, "Phở Bò Tái", "60000"),
                availableItem(closed, "Phở Bò Tái", "50000"),
                availableItem(open, "Burger Bò Phô Mai", "45000"));
        String prompt = "pho bo tai duoi 75k gan day";
        AiRetrievalResult result = service.retrieve(new AiRetrievalQuery(prompt, "none",
                service.parseIntent(prompt), null, null));
        assertThat(result.recommendations()).extracting(AiRecommendationItemView::restaurantId)
                .containsExactly(open.getId());
        org.mockito.Mockito.verify(menuItemPort).findRecommendationItems(
                org.mockito.ArgumentMatchers.eq(java.util.Set.of(open.getId())), org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.eq(new BigDecimal("75000")), org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    void excludesShellfishEvenWhenOnlyTheIngredientsNameIt() {
        Restaurant shop = activeRestaurant("Quán", "10.77", "106.70");
        MenuItemMetadata ingredients = metadata("unknown");
        ingredients.setIngredients(List.of("nghêu"));
        givenActiveCatalog(shop, availableItem(shop, "Nghêu Hấp Sả", "30000"),
                availableItem(shop, "Cháo", "30000", ingredients), availableItem(shop, "Đậu Hũ", "30000"));
        String prompt = "Đồ ăn không hải sản";
        AiRetrievalResult result = service.retrieve(new AiRetrievalQuery(prompt, "none",
                service.parseIntent(prompt), null, null));
        assertThat(result.recommendations()).extracting(AiRecommendationItemView::menuItemName)
                .containsExactly("Đậu Hũ");
    }

    @Test
    void aVietnameseMealForFourMustNotBeReplacedByDrinksDessertOrItalianFood() {
        Restaurant local = activeRestaurant("Local", "10.77", "106.70");
        Restaurant italian = activeRestaurant("Other", "10.77", "106.70");
        italian.setCuisineType("Italian");
        givenActiveCatalog(local, italian, availableItem(local, "Fresh Juice", "24000"),
                availableItem(local, "Chè Ba Màu", "35000"),
                availableItem(italian, "Bruschetta Cà Chua", "25000"),
                availableItem(local, "Cơm trưa", "50000"),
                availableItem(local, "Bún bò", "55000"));

        String prompt = "Cả nhóm 4 người, tổng ngân sách 200k, mỗi người một phần. Gợi ý món Việt không cay.";
        assertThat(service.retrieve(new AiRetrievalQuery(prompt, "none", service.parseIntent(prompt), null, null))
                .recommendations()).extracting(AiRecommendationItemView::menuItemName).containsExactly("Cơm trưa");
    }

    private void enableHybridSearch() {
        when(aiCatalogLexicalPort.isReady()).thenReturn(true);
        when(systemParameterPort.findById("ai.chat.hybrid_search.enabled"))
                .thenReturn(Optional.of(parameter("ai.chat.hybrid_search.enabled", null, "true")));
    }

    private com.foodya.backend.domain.entities.SystemParameter parameter(String key, String type, String value) {
        com.foodya.backend.domain.entities.SystemParameter parameter =
                new com.foodya.backend.domain.entities.SystemParameter();
        parameter.setKey(key);
        parameter.setValue(value);
        return parameter;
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
        when(menuItemPort.findRecommendationItems(any(), any(), any(), any())).thenReturn(items);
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
