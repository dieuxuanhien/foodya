package com.foodya.backend.application.dto;

import java.util.UUID;

/**
 * One menu item hit from the lexical (trigram) retrieval path. The score is the raw
 * word-similarity value, kept only for the retrieval trace; fusion consumes the rank.
 */
public record AiCatalogLexicalHit(
        UUID menuItemId,
        double similarity
) {
}
