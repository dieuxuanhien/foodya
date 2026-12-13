package com.foodya.backend.application.usecases.ai;

import com.foodya.backend.application.dto.AiCatalogChunkDocument;
import com.foodya.backend.application.ports.out.AiCatalogIndexPort;
import com.foodya.backend.application.ports.out.AiCatalogVectorPort;
import com.foodya.backend.application.ports.out.AiEmbeddingPort;
import com.foodya.backend.domain.entities.MenuItem;
import com.foodya.backend.domain.entities.Restaurant;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Catalog indexing module boundary: keeps the embedded vector snapshot aligned with the
 * active catalog. Re-embedding happens only when the chunk count no longer matches the
 * active item count or the refresh window has elapsed, so a quiet period does not pay a
 * full re-embed on the first request.
 */
public class AiCatalogIndexService implements AiCatalogIndexPort {

    private static final int RAG_REFRESH_SECONDS = 900;
    private static final String EMPTY_JSON = "{}";

    private final AiEmbeddingPort aiEmbeddingPort;
    private final AiCatalogVectorPort aiCatalogVectorPort;
    private volatile Instant lastRagSnapshotAt;

    public AiCatalogIndexService(AiEmbeddingPort aiEmbeddingPort, AiCatalogVectorPort aiCatalogVectorPort) {
        this.aiEmbeddingPort = aiEmbeddingPort;
        this.aiCatalogVectorPort = aiCatalogVectorPort;
    }

    @Override
    public void ensureSnapshot(Map<UUID, Restaurant> activeRestaurants,
                               Map<UUID, MenuItem> activeMenuItemsById) {
        Instant now = Instant.now();
        long chunkCount = aiCatalogVectorPort.countChunks();
        if (chunkCount == activeMenuItemsById.size()
                && lastRagSnapshotAt != null
                && now.isBefore(lastRagSnapshotAt.plusSeconds(RAG_REFRESH_SECONDS))) {
            return;
        }

        List<AiCatalogChunkDocument> chunks = new ArrayList<>();
        for (MenuItem item : activeMenuItemsById.values()) {
            Restaurant restaurant = activeRestaurants.get(item.getRestaurantId());
            if (restaurant == null) {
                continue;
            }
            String chunkText = buildCatalogChunk(item, restaurant);
            List<Double> embedding = aiEmbeddingPort.embedText(chunkText);
            if (embedding.isEmpty()) {
                continue;
            }
            chunks.add(new AiCatalogChunkDocument(
                    item.getId(),
                    item.getRestaurantId(),
                    chunkText,
                    EMPTY_JSON,
                    embedding
            ));
        }

        if (!chunks.isEmpty()) {
            aiCatalogVectorPort.replaceSnapshot(chunks);
            lastRagSnapshotAt = now;
        }
    }

    private static String buildCatalogChunk(MenuItem item, Restaurant restaurant) {
        return "menu_item=" + safe(item.getName())
                + " | description=" + safe(item.getDescription())
                + " | price=" + item.getPrice()
                + " | restaurant=" + safe(restaurant.getName())
                + " | cuisine=" + safe(restaurant.getCuisineType())
                + " | rating=" + safeDecimal(restaurant.getAvgRating())
                + " | open=" + restaurant.isOpen();
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static String safeDecimal(BigDecimal value) {
        if (value == null) {
            return "n/a";
        }
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
