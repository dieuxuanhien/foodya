package com.foodya.backend.application.ports.out;

import com.foodya.backend.application.dto.AiGenerationRequest;

/**
 * Generation module boundary: turns retrieved recommendations into the user-facing summary.
 */
public interface AiGenerationPort {

    String generateSummary(AiGenerationRequest request);
}
