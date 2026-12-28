package com.foodya.backend.application.usecases.ai;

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Vietnamese shorthand and vocabulary expansion. Written for manual execution:
 * mvn -Dtest=VietnameseIntentExpansionTest test
 */
class VietnameseIntentExpansionTest {

    private AiIntentRetrievalService service;

    @BeforeEach
    void setUp() {
        MenuItemPort menuItemPort = mock(MenuItemPort.class);
        RestaurantPort restaurantPort = mock(RestaurantPort.class);
        SystemParameterPort systemParameterPort = mock(SystemParameterPort.class);
        when(restaurantPort.findAll()).thenReturn(List.of());
        when(menuItemPort.findByActiveTrueAndDeletedAtIsNullAndNameContainingIgnoreCase(anyString()))
                .thenReturn(List.of());
        when(systemParameterPort.findById(anyString())).thenReturn(Optional.empty());
        service = new AiIntentRetrievalService(
                menuItemPort,
                restaurantPort,
                systemParameterPort,
                mock(GeoPort.class),
                mock(WeatherCacheService.class),
                mock(AiEmbeddingPort.class),
                mock(AiCatalogVectorPort.class),
                mock(com.foodya.backend.application.ports.out.AiCatalogLexicalPort.class));
    }

    @Test
    void teencodeNegationIsUnderstood() {
        RecommendationIntent intent = service.parseIntent("hok cay");

        assertThat(intent.requireNotSpicy()).isTrue();
    }

    @Test
    void teencodePeopleCountIsUnderstood() {
        RecommendationIntent intent = service.parseIntent("4ng duoi 200k");

        assertThat(intent.peopleCount()).isEqualTo(4);
        assertThat(intent.maxPrice()).isEqualByComparingTo(new BigDecimal("50000"));
    }

    @Test
    void groupBudgetIsSharedOnlyWhenItIsNotPerPerson() {
        RecommendationIntent group = service.parseIntent(
                "Cả nhóm 4 người, tổng ngân sách 200k, mỗi người một phần. Gợi ý món Việt không cay.");
        assertThat(group.nearbyRestaurantQuery()).isFalse();
        assertThat(group.peopleCount()).isEqualTo(4);
        assertThat(group.maxPrice()).isEqualByComparingTo("50000");
        assertThat(group.requireNotSpicy()).isTrue();
        assertThat(service.parseIntent("3 người tổng 200k").maxPrice()).isEqualByComparingTo("66666");
        assertThat(service.parseIntent("Tổng dưới 200k cho 4 người").maxPrice()).isEqualByComparingTo("50000");
        assertThat(service.parseIntent("4 người mỗi người 200k").maxPrice()).isEqualByComparingTo("200000");
        assertThat(service.parseIntent("4ng 200k/người").maxPrice()).isEqualByComparingTo("200000");
    }

    @Test
    void bareHundredsAreTreatedAsThousands() {
        RecommendationIntent intent = service.parseIntent("dưới 80");

        assertThat(intent.maxPrice()).isEqualByComparingTo(new BigDecimal("80000"));
    }

    @Test
    void synonymExpansionAddsEnglishTermsForLexicalSearch() {
        String expanded = VietnameseSynonyms.expand("mon cay");

        assertThat(expanded).contains("spicy");
        assertThat(expanded).startsWith("mon cay");
    }

    @Test
    void unknownTextIsReturnedUnchanged() {
        assertThat(VietnameseSynonyms.expand("khong co tu khoa")).isEqualTo("khong co tu khoa");
    }
}
