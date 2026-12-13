package com.foodya.backend.application.ports.out;

import com.foodya.backend.application.dto.AiRetrievalRequest;
import com.foodya.backend.application.dto.AiRetrievalResult;
import com.foodya.backend.application.dto.RecommendationIntent;

/**
 * Intent parsing and candidate retrieval module boundary.
 */
public interface AiRetrievalPort {

    RecommendationIntent parseIntent(String prompt);

    AiRetrievalResult retrieve(AiRetrievalRequest request);
}
