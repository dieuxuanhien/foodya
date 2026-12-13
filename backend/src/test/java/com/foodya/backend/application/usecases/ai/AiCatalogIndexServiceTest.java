package com.foodya.backend.application.usecases.ai;

import com.foodya.backend.application.dto.AiCatalogChunkDocument;
import com.foodya.backend.application.ports.out.AiCatalogVectorPort;
import com.foodya.backend.application.ports.out.AiEmbeddingPort;
import com.foodya.backend.domain.entities.MenuItem;
import com.foodya.backend.domain.entities.Restaurant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AiCatalogIndexServiceTest {

    private AiEmbeddingPort aiEmbeddingPort;
    private AiCatalogVectorPort aiCatalogVectorPort;
    private AiCatalogIndexService service;

    @BeforeEach
    void setUp() {
        aiEmbeddingPort = mock(AiEmbeddingPort.class);
        aiCatalogVectorPort = mock(AiCatalogVectorPort.class);
        service = new AiCatalogIndexService(aiEmbeddingPort, aiCatalogVectorPort);
        when(aiEmbeddingPort.embedText(anyString())).thenReturn(List.of(0.1, 0.2));
    }

    @Test
    void buildsOneChunkPerActiveItemUsingTheStableChunkTemplate() {
        Restaurant restaurant = restaurant("Pho Chef");
        MenuItem item = item(restaurant, "Pho Bo", "65000");
        when(aiCatalogVectorPort.countChunks()).thenReturn(0L);

        service.ensureSnapshot(Map.of(restaurant.getId(), restaurant), Map.of(item.getId(), item));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<AiCatalogChunkDocument>> captor = ArgumentCaptor.forClass(List.class);
        verify(aiCatalogVectorPort).replaceSnapshot(captor.capture());
        assertThat(captor.getValue()).hasSize(1);
        AiCatalogChunkDocument chunk = captor.getValue().get(0);
        assertThat(chunk.menuItemId()).isEqualTo(item.getId());
        assertThat(chunk.restaurantId()).isEqualTo(restaurant.getId());
        assertThat(chunk.metadataJson()).isEqualTo("{}");
        assertThat(chunk.embedding()).containsExactly(0.1, 0.2);
        assertThat(chunk.chunkText()).isEqualTo(
                "menu_item=Pho Bo | description=Pho Bo description | price=65000"
                        + " | restaurant=Pho Chef | cuisine=Vietnamese | rating=4.50 | open=true");
    }

    @Test
    void skipsReembeddingWithinTheRefreshWindowWhenCatalogSizeIsUnchanged() {
        Restaurant restaurant = restaurant("Pho Chef");
        MenuItem item = item(restaurant, "Pho Bo", "65000");
        when(aiCatalogVectorPort.countChunks()).thenReturn(1L);

        service.ensureSnapshot(Map.of(restaurant.getId(), restaurant), Map.of(item.getId(), item));
        service.ensureSnapshot(Map.of(restaurant.getId(), restaurant), Map.of(item.getId(), item));

        verify(aiEmbeddingPort, times(1)).embedText(anyString());
        verify(aiCatalogVectorPort, times(1)).replaceSnapshot(anyList());
    }

    @Test
    void catalogSizeChangeForcesARebuild() {
        Restaurant restaurant = restaurant("Pho Chef");
        MenuItem first = item(restaurant, "Pho Bo", "65000");
        MenuItem second = item(restaurant, "Pho Ga", "62000");
        when(aiCatalogVectorPort.countChunks()).thenReturn(1L);

        service.ensureSnapshot(Map.of(restaurant.getId(), restaurant), Map.of(first.getId(), first));
        service.ensureSnapshot(Map.of(restaurant.getId(), restaurant),
                Map.of(first.getId(), first, second.getId(), second));

        verify(aiEmbeddingPort, times(3)).embedText(anyString());
        verify(aiCatalogVectorPort, times(2)).replaceSnapshot(anyList());
    }

    @Test
    void itemsWithoutAnActiveRestaurantAreSkipped() {
        Restaurant restaurant = restaurant("Pho Chef");
        MenuItem item = item(restaurant, "Pho Bo", "65000");
        when(aiCatalogVectorPort.countChunks()).thenReturn(0L);

        service.ensureSnapshot(Map.of(), Map.of(item.getId(), item));

        verify(aiEmbeddingPort, never()).embedText(anyString());
        verify(aiCatalogVectorPort, never()).replaceSnapshot(anyList());
    }

    private Restaurant restaurant(String name) {
        Restaurant restaurant = new Restaurant();
        restaurant.setId(UUID.randomUUID());
        restaurant.setName(name);
        restaurant.setCuisineType("Vietnamese");
        restaurant.setAvgRating(new BigDecimal("4.5"));
        restaurant.setOpen(true);
        return restaurant;
    }

    private MenuItem item(Restaurant restaurant, String name, String price) {
        MenuItem item = new MenuItem();
        item.setId(UUID.randomUUID());
        item.setRestaurantId(restaurant.getId());
        item.setName(name);
        item.setDescription(name + " description");
        item.setPrice(new BigDecimal(price));
        item.setActive(true);
        item.setAvailable(true);
        return item;
    }
}
