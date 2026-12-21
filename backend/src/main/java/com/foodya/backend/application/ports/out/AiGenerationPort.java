package com.foodya.backend.application.ports.out;

import com.foodya.backend.application.dto.AiGenerationRequest;
import com.foodya.backend.application.dto.AiGenerationResult;

/**
 * Generation module boundary: runs the schema-constrained recommendation call and returns a
 * validated result. Item names, prices, images and restaurant details are never taken from the
 * model; callers render them from the catalog.
 */
public interface AiGenerationPort {

    AiGenerationResult generate(AiGenerationRequest request);
}
