package com.foodya.backend.application.usecases.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodya.backend.application.dto.AiCatalogChunkDocument;
import com.foodya.backend.application.ports.out.AiCatalogIndexPort;
import com.foodya.backend.application.ports.out.AiCatalogVectorPort;
import com.foodya.backend.application.ports.out.AiEmbeddingPort;
import com.foodya.backend.application.ports.out.AiEmbeddingTaskType;
import com.foodya.backend.domain.entities.MenuItem;
import com.foodya.backend.domain.entities.Restaurant;
import com.foodya.backend.domain.value_objects.MenuItemMetadata;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Catalog indexing module boundary: keeps the embedded vector snapshot aligned with the
 * active catalog.
 *
 * <p>Chunk text is built from <strong>stable</strong> fields only. Price, rating,
 * availability, open state and distance are deliberately excluded: they change without the
 * dish changing, so embedding them would force a re-embed on every price edit and leave
 * vectors quoting stale prices. Those values belong in retrieval filters, not in embeddings.
 *
 * <p>A content hash per item lets a rebuild skip rows whose chunk text has not changed, so
 * re-indexing is cheap and idempotent.
 */
public class AiCatalogIndexService implements AiCatalogIndexPort {

    private static final int RAG_REFRESH_SECONDS = 900;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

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
        long chunkCount = aiCatalogVectorPort.countChunks();
        if (chunkCount == activeMenuItemsById.size()
                && lastRagSnapshotAt != null
                && Instant.now().isBefore(lastRagSnapshotAt.plusSeconds(RAG_REFRESH_SECONDS))) {
            return;
        }

        Map<UUID, String> existingHashes = aiCatalogVectorPort.findContentHashes();
        List<AiCatalogChunkDocument> chunks = new ArrayList<>();
        for (MenuItem item : activeMenuItemsById.values()) {
            Restaurant restaurant = activeRestaurants.get(item.getRestaurantId());
            if (restaurant == null) {
                continue;
            }
            String chunkText = buildCatalogChunk(item, restaurant);
            String contentHash = sha256(chunkText);
            if (contentHash.equals(existingHashes.get(item.getId()))) {
                continue;
            }
            // Index text is a document, not a query: embed it with RETRIEVAL_DOCUMENT.
            List<Double> embedding = aiEmbeddingPort.embedText(chunkText, AiEmbeddingTaskType.DOCUMENT);
            if (embedding.isEmpty()) {
                continue;
            }
            chunks.add(new AiCatalogChunkDocument(
                    item.getId(),
                    item.getRestaurantId(),
                    chunkText,
                    metadataJson(item),
                    contentHash,
                    embedding
            ));
        }

        if (!chunks.isEmpty()) {
            aiCatalogVectorPort.upsertChunks(chunks);
            lastRagSnapshotAt = Instant.now();
        }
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
}
