package com.foodya.backend.application.ports.out;

import com.foodya.backend.application.dto.AiCatalogChunkDocument;
import com.foodya.backend.application.dto.AiCatalogSearchQuery;
import com.foodya.backend.application.dto.AiCatalogVectorHit;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface AiCatalogVectorPort {

    boolean isReady();

    long countChunks();

    void replaceSnapshot(List<AiCatalogChunkDocument> chunks);

    /**
     * Content hash currently stored for each indexed menu item, used to skip re-embedding
     * items whose chunk text has not changed.
     */
    Map<UUID, String> findContentHashes();

    /**
     * Insert or update chunks in place. Rows whose menu item is already indexed are updated,
     * never duplicated.
     */
    void upsertChunks(List<AiCatalogChunkDocument> chunks);

    /**
     * Similarity search constrained by every filter on the query. The filters are applied by
     * the database before vector ordering; there is deliberately no method that accepts a
     * bare result count, so no caller can retrieve across an inactive, unavailable or
     * unapproved catalog.
     */
    List<AiCatalogVectorHit> search(AiCatalogSearchQuery query);
}
