package com.foodya.backend.application.ports.in;

import com.foodya.backend.application.dto.AiCatalogRebuildJob;

/**
 * Administrative entry point for catalog index maintenance. Always asynchronous: the call
 * acquires or observes the rebuild lock, hands the work to the catalog worker, and returns.
 */
public interface AiCatalogRebuildUseCase {

    AiCatalogRebuildJob requestRebuild();
}
