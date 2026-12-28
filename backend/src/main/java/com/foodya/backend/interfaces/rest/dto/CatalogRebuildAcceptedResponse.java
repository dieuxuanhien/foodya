package com.foodya.backend.interfaces.rest.dto;

import java.util.UUID;

/**
 * Acknowledgement of an administrative catalog rebuild. The rebuild runs on the catalog worker;
 * this is not a completion report.
 */
public record CatalogRebuildAcceptedResponse(
        UUID jobId,
        String status
) {
}
