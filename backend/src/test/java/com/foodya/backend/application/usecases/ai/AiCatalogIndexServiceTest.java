package com.foodya.backend.application.usecases.ai;

import com.foodya.backend.application.dto.AiCatalogChunkDocument;
import com.foodya.backend.application.ports.out.AiCatalogVectorPort;
import com.foodya.backend.application.ports.out.AiEmbeddingPort;
import com.foodya.backend.application.ports.out.MenuItemPort;
import com.foodya.backend.application.ports.out.RestaurantPort;
import com.foodya.backend.domain.entities.MenuItem;
import com.foodya.backend.domain.entities.Restaurant;
import com.foodya.backend.domain.value_objects.MenuItemMetadata;
import com.foodya.backend.domain.value_objects.RestaurantStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The catalog index builds chunks from stable fields only and skips re-embedding via content
 * hashes. These tests pin that contract: no volatile data (price, rating, availability, open
 * state) may appear in chunk text, an unchanged item must never be re-embedded, and a rebuild
 * embeds all changed items in one batched call instead of one provider call per item.
 */
class AiCatalogIndexServiceTest {

    private Restaurant restaurant;
    private MenuItem item;
    private AiEmbeddingPort aiEmbeddingPort;
    private AiCatalogVectorPort aiCatalogVectorPort;
    private MenuItemPort menuItemPort;
    private RestaurantPort restaurantPort;
    private AiCatalogIndexService service;

    @BeforeEach
    void setUp() {
        restaurant = restaurant("Pho Chef");
        item = item(restaurant, "Pho Bo", "65000");
        aiEmbeddingPort = mock(AiEmbeddingPort.class);
        aiCatalogVectorPort = mock(AiCatalogVectorPort.class);
        menuItemPort = mock(MenuItemPort.class);
        restaurantPort = mock(RestaurantPort.class);
        service = new AiCatalogIndexService(
                menuItemPort, restaurantPort, aiEmbeddingPort, aiCatalogVectorPort);

        when(restaurantPort.findAll()).thenReturn(List.of(restaurant));
        when(menuItemPort.findByActiveTrueAndAvailableTrueAndDeletedAtIsNull()).thenReturn(List.of(item));
        when(aiCatalogVectorPort.isReady()).thenReturn(true);
        when(aiCatalogVectorPort.findContentHashes()).thenReturn(Map.of());
        when(aiEmbeddingPort.embedTexts(anyList(), any())).thenReturn(List.of(List.of(0.1, 0.2)));
    }

    @Test
    void rebuildBuildsOneChunkPerActiveItemUsingTheStableChunkTemplate() {
        service.rebuild();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<AiCatalogChunkDocument>> captor = ArgumentCaptor.forClass(List.class);
        verify(aiCatalogVectorPort).upsertChunks(captor.capture());
        assertThat(captor.getValue()).hasSize(1);
        AiCatalogChunkDocument chunk = captor.getValue().get(0);
        assertThat(chunk.menuItemId()).isEqualTo(item.getId());
        assertThat(chunk.restaurantId()).isEqualTo(restaurant.getId());
        assertThat(chunk.metadataJson()).isEqualTo("{}");
        assertThat(chunk.contentHash()).isNotBlank();
        assertThat(chunk.embedding()).containsExactly(0.1, 0.2);
        assertThat(chunk.chunkText())
                .contains("menu_item=Pho Bo")
                .contains("restaurant=Pho Chef")
                .doesNotContain("price")
                .doesNotContain("rating")
                .doesNotContain("open=");
    }

    @Test
    void chunkTextCarriesMetadataIngredientsAndCuisine() {
        MenuItemMetadata metadata = new MenuItemMetadata();
        metadata.setNameVi("Phở Bò");
        metadata.setNameEn("Beef Pho");
        metadata.setIngredients(List.of("Rice Noodles", "beef"));
        metadata.setCuisineType("vietnamese");
        metadata.setAllergens(List.of("gluten"));
        item.setMetadata(metadata);

        service.rebuild();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<AiCatalogChunkDocument>> captor = ArgumentCaptor.forClass(List.class);
        verify(aiCatalogVectorPort).upsertChunks(captor.capture());
        AiCatalogChunkDocument chunk = captor.getValue().get(0);
        assertThat(chunk.chunkText())
                .contains("name_vi=Phở Bò")
                .contains("name_en=Beef Pho")
                .contains("ingredients=rice noodles, beef")
                .contains("cuisine=vietnamese")
                .doesNotContain("price=");
        assertThat(chunk.metadataJson()).contains("allergens").contains("gluten");
    }

    @Test
    void rebuildEmbedsAllChangedItemsInOneBatchedRequest() {
        MenuItem second = item(restaurant, "Pho Ga", "62000");
        MenuItem third = item(restaurant, "Com Tam", "45000");
        when(menuItemPort.findByActiveTrueAndAvailableTrueAndDeletedAtIsNull())
                .thenReturn(List.of(item, second, third));
        when(aiEmbeddingPort.embedTexts(anyList(), any()))
                .thenReturn(List.of(List.of(0.1), List.of(0.2), List.of(0.3)));

        service.rebuild();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> texts = ArgumentCaptor.forClass(List.class);
        verify(aiEmbeddingPort, times(1)).embedTexts(texts.capture(), any());
        assertThat(texts.getValue()).hasSize(3);
        verify(aiEmbeddingPort, never()).embedText(anyString(), any());
        verify(aiCatalogVectorPort, times(1)).upsertChunks(anyList());
    }

    @Test
    void rebuildSkipsUnchangedItemsByContentHash() {
        // Independently computed SHA-256 of the stable chunk text for this fixture.
        when(aiCatalogVectorPort.findContentHashes())
                .thenReturn(Map.of(item.getId(),
                        "3af0eaaa8d1f072de28a030a7c911dd04dd8058345ae9a0a921984aaf5128b0d"));

        service.rebuild();

        verifyNoInteractions(aiEmbeddingPort);
        verify(aiCatalogVectorPort, never()).upsertChunks(anyList());
    }

    @Test
    void secondRebuildOverAnUnchangedCatalogReembedsZeroRows() {
        service.rebuild();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<AiCatalogChunkDocument>> captor = ArgumentCaptor.forClass(List.class);
        verify(aiCatalogVectorPort).upsertChunks(captor.capture());
        AiCatalogChunkDocument chunk = captor.getValue().get(0);
        when(aiCatalogVectorPort.findContentHashes())
                .thenReturn(Map.of(item.getId(), chunk.contentHash()));

        service.rebuild();

        verify(aiEmbeddingPort, times(1)).embedTexts(anyList(), any());
        verify(aiCatalogVectorPort, times(1)).upsertChunks(anyList());
    }

    @Test
    void itemsWithoutAnActiveRestaurantAreSkipped() {
        when(restaurantPort.findAll()).thenReturn(List.of());

        service.rebuild();

        verifyNoInteractions(aiEmbeddingPort);
        verify(aiCatalogVectorPort, never()).upsertChunks(anyList());
    }

    @Test
    void rebuildIsANoopWhenTheVectorStoreIsNotReady() {
        when(aiCatalogVectorPort.isReady()).thenReturn(false);

        service.rebuild();

        verify(menuItemPort, never()).findByActiveTrueAndAvailableTrueAndDeletedAtIsNull();
        verifyNoInteractions(aiEmbeddingPort);
    }

    private Restaurant restaurant(String name) {
        Restaurant restaurant = new Restaurant();
        restaurant.setId(UUID.randomUUID());
        restaurant.setName(name);
        restaurant.setCuisineType("Vietnamese");
        restaurant.setAvgRating(new BigDecimal("4.5"));
        restaurant.setOpen(true);
        restaurant.setStatus(RestaurantStatus.ACTIVE);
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
