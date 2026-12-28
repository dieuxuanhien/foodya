package com.foodya.backend.application.ports.out;

/**
 * Catalog indexing module boundary: rebuilds the embedded catalog snapshot from the currently
 * active catalog. Invoked by asynchronous triggers only, never from a customer request.
 */
public interface AiCatalogIndexPort {

    /**
     * Re-embed every active menu item whose chunk text changed, skipping unchanged rows via the
     * stored content hash. Idempotent: an unchanged catalog embeds zero rows.
     */
    void rebuild();
}
