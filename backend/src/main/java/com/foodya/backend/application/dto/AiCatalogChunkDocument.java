package com.foodya.backend.application.dto;

import java.util.List;
import java.util.UUID;

public record AiCatalogChunkDocument(
        UUID menuItemId,
        UUID restaurantId,
        String chunkText,
        String metadataJson,
        String contentHash,
        List<Double> embedding
) {
}
