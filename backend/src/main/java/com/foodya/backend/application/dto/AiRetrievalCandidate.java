package com.foodya.backend.application.dto;

import java.util.UUID;

/**
 * One ranked retrieval candidate. The identifier points at a menu item; the score is the shipped
 * deterministic ranking score. No price, name or restaurant is carried here — callers resolve
 * facts from the catalog, which is what keeps generation grounded.
 */
public record AiRetrievalCandidate(
        UUID menuItemId,
        double score
) {
}
