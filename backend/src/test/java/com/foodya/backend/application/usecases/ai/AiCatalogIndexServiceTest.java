package com.foodya.backend.application.usecases.ai;

import com.foodya.backend.application.dto.AiCatalogChunkDocument;
import com.foodya.backend.application.ports.out.AiCatalogVectorPort;
import com.foodya.backend.application.ports.out.AiEmbeddingPort;
import com.foodya.backend.application.ports.out.AiEmbeddingTaskType;
import com.foodya.backend.domain.entities.MenuItem;
import com.foodya.backend.domain.entities.Restaurant;
import com.foodya.backend.domain.value_objects.MenuItemMetadata;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The catalog index builds chunks from stable fields only and skips re-embedding via content
 * hashes. These tests pin that contract: no volatile data (price, rating, availability, open
 * state) may appear in chunk text, and an unchanged item must never be re-embedded.
 */
class AiCatalogIndexServiceTest {

    private AiEmbeddingPort aiEmbeddingPort;
    private AiCatalogVectorPort aiCatalogVectorPort;
    private AiCatalogIndexService service;

    @BeforeEach
    void setUp() {
        aiEmbeddingPort = mock(AiEmbeddingPort.class);
        aiCatalogVectorPort = mock(AiCatalogVectorPort.class);
        service = new AiCatalogIndexService(aiEmbeddingPort, aiCatalogVectorPort);
        when(aiEmbeddingPort.embedText(anyString(), any())).thenReturn(List.of(0.1, 0.2));
    }

    @Test
    void buildsOneChunkPerActiveItemUsingTheStableChunkTemplate() {
        Restaurant restaurant = restaurant("Pho Chef");
        MenuItem item = item(restaurant, "Pho Bo", "65000");
        when(aiCatalogVectorPort.countChunks()).thenReturn(0L);
        when(aiCatalogVectorPort.findContentHashes()).thenReturn(Map.of());

        service.ensureSnapshot(Map.of(restaurant.getId(), restaurant), Map.of(item.getId(), item));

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
        Restaurant restaurant = restaurant("Pho Chef");
        MenuItem item = item(restaurant, "Pho Bo", "65000");
        MenuItemMetadata metadata = new MenuItemMetadata();
        metadata.setNameVi("Phở Bò");
        metadata.setNameEn("Beef Pho");
        metadata.setIngredients(List.of("Rice Noodles", "beef"));
        metadata.setCuisineType("vietnamese");
        metadata.setAllergens(List.of("gluten"));
        item.setMetadata(metadata);
        when(aiCatalogVectorPort.countChunks()).thenReturn(0L);
        when(aiCatalogVectorPort.findContentHashes()).thenReturn(Map.of());

        service.ensureSnapshot(Map.of(restaurant.getId(), restaurant), Map.of(item.getId(), item));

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
    void skipsReembeddingWithinTheRefreshWindowWhenCatalogSizeIsUnchanged() {
        Restaurant restaurant = restaurant("Pho Chef");
        MenuItem item = item(restaurant, "Pho Bo", "65000");
        when(aiCatalogVectorPort.countChunks()).thenReturn(1L);

        service.ensureSnapshot(Map.of(restaurant.getId(), restaurant), Map.of(item.getId(), item));
        service.ensureSnapshot(Map.of(restaurant.getId(), restaurant), Map.of(item.getId(), item));

        verify(aiEmbeddingPort, times(1)).embedText(anyString(), eq(AiEmbeddingTaskType.DOCUMENT));
        verify(aiCatalogVectorPort, times(1)).upsertChunks(anyList());
    }

    @Test
    void unchangedItemsAreSkippedByContentHash() {
        Restaurant restaurant = restaurant("Pho Chef");
        MenuItem item = item(restaurant, "Pho Bo", "65000");
        when(aiCatalogVectorPort.countChunks()).thenReturn(0L);
        // First build produces the chunk and its hash; second sees the same hash and skips.
        when(aiCatalogVectorPort.findContentHashes())
                .thenReturn(Map.of())
                .thenReturn(Map.of(item.getId(), chunkHashFor(item, restaurant)));

        service.ensureSnapshot(Map.of(restaurant.getId(), restaurant), Map.of(item.getId(), item));
        service.ensureSnapshot(Map.of(restaurant.getId(), restaurant), Map.of(item.getId(), item));

        verify(aiEmbeddingPort, times(1)).embedText(anyString(), eq(AiEmbeddingTaskType.DOCUMENT));
        verify(aiCatalogVectorPort, times(1)).upsertChunks(anyList());
    }

    @Test
    void catalogSizeChangeForcesARebuild() {
        Restaurant restaurant = restaurant("Pho Chef");
        MenuItem first = item(restaurant, "Pho Bo", "65000");
        MenuItem second = item(restaurant, "Pho Ga", "62000");
        when(aiCatalogVectorPort.countChunks()).thenReturn(1L);
        when(aiCatalogVectorPort.findContentHashes()).thenReturn(Map.of());

        service.ensureSnapshot(Map.of(restaurant.getId(), restaurant), Map.of(first.getId(), first));
        service.ensureSnapshot(Map.of(restaurant.getId(), restaurant),
                Map.of(first.getId(), first, second.getId(), second));

        verify(aiEmbeddingPort, times(3)).embedText(anyString(), eq(AiEmbeddingTaskType.DOCUMENT));
        verify(aiCatalogVectorPort, times(2)).upsertChunks(anyList());
    }

    @Test
    void itemsWithoutAnActiveRestaurantAreSkipped() {
        Restaurant restaurant = restaurant("Pho Chef");
        MenuItem item = item(restaurant, "Pho Bo", "65000");
        when(aiCatalogVectorPort.countChunks()).thenReturn(0L);

        service.ensureSnapshot(Map.of(), Map.of(item.getId(), item));

        verify(aiEmbeddingPort, never()).embedText(anyString(), eq(AiEmbeddingTaskType.DOCUMENT));
        verify(aiCatalogVectorPort, never()).upsertChunks(anyList());
    }

    private String chunkHashFor(MenuItem item, Restaurant restaurant) {
        // Recompute the same hash the service derives, via a service instance's own template.
        String chunk = "menu_item=" + item.getName()
                + " | description=" + item.getDescription()
                + " | restaurant=" + restaurant.getName()
                + " | cuisine=" + restaurant.getCuisineType();
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            return java.util.HexFormat.of().formatHex(digest.digest(chunk.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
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
