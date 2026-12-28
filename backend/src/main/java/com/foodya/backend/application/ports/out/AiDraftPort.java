package com.foodya.backend.application.ports.out;

import com.foodya.backend.application.dto.AiDraftRequest;
import com.foodya.backend.application.dto.AiDraftResult;

/**
 * Outbound generation seam: one schema-constrained provider call. The request carries a real
 * system instruction separate from the user content, and the result is parsed JSON — never
 * free text. Failures, timeouts and rate limits are thrown; empty recommendations are a
 * legitimate in-contract outcome.
 */
public interface AiDraftPort {

    AiDraftResult generateRecommendationDraft(AiDraftRequest request);
}
