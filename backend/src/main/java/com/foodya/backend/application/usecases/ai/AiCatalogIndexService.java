package com.foodya.backend.application.usecases.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodya.backend.application.dto.AiCatalogChunkDocument;
import com.foodya.backend.application.ports.out.AiCatalogIndexPort;
import com.foodya.backend.application.ports.out.AiCatalogVectorPort;
import com.foodya.backend.application.ports.out.AiEmbeddingPort;
import com.foodya.backend.application.ports.out.AiEmbeddingTaskType;
import com.foodya.backend.application.ports.out.MenuItemPort;
import com.foodya.backend.application.ports.out.RestaurantPort;
import com.foodya.backend.domain.entities.MenuItem;
import com.foodya.backend.domain.entities.Restaurant;
import com.foodya.backend.domain.value_objects.MenuItemMetadata;
import com.foodya.backend.domain.value_objects.RestaurantStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Catalog indexing module boundary: keeps the embedded vector snapshot aligned with the
 * active catalog.
 *
 * <p>Rebuilds run off the request path. An authenticated admin trigger, a debounced listener on
 * menu item writes, or the nightly reindex calls {@link #rebuild()}; no customer request does.
 *
 * <p>Chunk text is built from <strong>stable</strong> fields only. Price, rating,
 * availability, open state and distance are deliberately excluded: they change without the
 * dish changing, so embedding them would force a re-embed on every price edit and leave
 * vectors quoting stale prices. Those values belong in retrieval filters, not in embeddings.
 *
 * <p>A content hash per item lets a rebuild skip rows whose chunk text has not changed, so
 * re-indexing is cheap and idempotent. Changed items are embedded in batches through
 * {@link AiEmbeddingPort#embedTexts(List)}, never one provider call per item.
 */
public class AiCatalogIndexService implements AiCatalogIndexPort {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final Logger LOG = LoggerFactory.getLogger(AiCatalogIndexService.class);

    private final AiEmbeddingPort aiEmbeddingPort;
    private final AiCatalogVectorPort aiCatalogVectorPort;
    private final MenuItemPort menuItemPort;
    private final RestaurantPort restaurantPort;

    public AiCatalogIndexService(MenuItemPort menuItemPort,
                                 RestaurantPort restaurantPort,
                                 AiEmbeddingPort aiEmbeddingPort,
                                 AiCatalogVectorPort aiCatalogVectorPort) {
        this.menuItemPort = menuItemPort;
        this.restaurantPort = restaurantPort;
        this.aiEmbeddingPort = aiEmbeddingPort;
        this.aiCatalogVectorPort = aiCatalogVectorPort;
    }

    @Override
    public void rebuild() {
        if (!aiCatalogVectorPort.isReady()) {
            return;
        }

        Map<UUID, Restaurant> activeRestaurants = activeRestaurantsById();
        Map<UUID, String> existingHashes = aiCatalogVectorPort.findContentHashes();

        List<ChangedChunk> changed = new ArrayList<>();
        List<MenuItem> items = menuItemPort.findByActiveTrueAndAvailableTrueAndDeletedAtIsNull();
        LOG.info("Catalog rebuild: items={} activeRestaurants={} existingChunks={}",
                items.size(), activeRestaurants.size(), existingHashes.size());
        for (MenuItem item : items) {
            Restaurant restaurant = activeRestaurants.get(item.getRestaurantId());
            if (restaurant == null) {
                continue;
            }
            String chunkText = buildCatalogChunk(item, restaurant);
            String contentHash = sha256(chunkText);
            if (contentHash.equals(existingHashes.get(item.getId()))) {
                continue;
            }
            changed.add(new ChangedChunk(item, chunkText, contentHash));
        }

        if (changed.isEmpty()) {
            return;
        }

        List<List<Double>> embeddings = aiEmbeddingPort.embedTexts(
                changed.stream().map(chunk -> chunk.chunkText).toList(),
                AiEmbeddingTaskType.DOCUMENT);
        LOG.info("Catalog rebuild: changed={} embeddings={}", changed.size(), embeddings.size());
        List<AiCatalogChunkDocument> chunks = new ArrayList<>(changed.size());
        for (int index = 0; index < changed.size(); index++) {
            List<Double> embedding = index < embeddings.size() ? embeddings.get(index) : List.of();
            if (embedding == null || embedding.isEmpty()) {
                continue;
            }
            ChangedChunk chunk = changed.get(index);
            chunks.add(new AiCatalogChunkDocument(
                    chunk.item.getId(),
                    chunk.item.getRestaurantId(),
                    chunk.chunkText,
                    metadataJson(chunk.item),
                    chunk.contentHash,
                    embedding
            ));
        }

        if (!chunks.isEmpty()) {
            aiCatalogVectorPort.upsertChunks(chunks);
        }
    }

    private Map<UUID, Restaurant> activeRestaurantsById() {
        return restaurantPort.findAll().stream()
                .filter(restaurant -> restaurant.getStatus() == RestaurantStatus.ACTIVE)
                .collect(LinkedHashMap::new, (map, restaurant) -> map.put(restaurant.getId(), restaurant), Map::putAll);
    }

    /**
     * Stable fields only. No price, rating, availability or open state — see the class note.
     */
    private static String buildCatalogChunk(MenuItem item, Restaurant restaurant) {
        MenuItemMetadata metadata = item.getMetadata();
        StringBuilder chunk = new StringBuilder("menu_item=").append(safe(item.getName()));
        if (metadata != null) {
            appendIfPresent(chunk, "name_vi", metadata.getNameVi());
            appendIfPresent(chunk, "name_en", metadata.getNameEn());
            appendIfPresent(chunk, "description_vi", metadata.getDescriptionVi());
            appendIfPresent(chunk, "description_en", metadata.getDescriptionEn());
            appendIfPresent(chunk, "ingredients", String.join(", ", metadata.normalizedIngredients()));
            appendIfPresent(chunk, "dietary", String.join(", ", metadata.getDietaryTags()));
            appendIfPresent(chunk, "meal_types", String.join(", ", metadata.getMealTypes()));
            appendIfPresent(chunk, "cuisine", metadata.getCuisineType());
        }
        chunk.append(" | description=").append(safe(item.getDescription()));
        chunk.append(" | restaurant=").append(safe(restaurant.getName()));
        chunk.append(" | cuisine=").append(safe(restaurant.getCuisineType()));
        return chunk.toString();
    }

    private static void appendIfPresent(StringBuilder chunk, String key, String value) {
        if (value != null && !value.isBlank()) {
            chunk.append(" | ").append(key).append('=').append(value);
        }
    }

    private static String metadataJson(MenuItem item) {
        if (item.getMetadata() == null) {
            return "{}";
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(item.getMetadata());
        } catch (Exception ex) {
            return "{}";
        }
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private record ChangedChunk(MenuItem item, String chunkText, String contentHash) {
    }
}
