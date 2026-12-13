package com.foodya.backend.application.ports.out;

import com.foodya.backend.domain.entities.MenuItem;
import com.foodya.backend.domain.entities.Restaurant;

import java.util.Map;
import java.util.UUID;

/**
 * Catalog indexing module boundary: keeps the embedded catalog snapshot in sync with the
 * active catalog. Callers supply the already-loaded active catalog so the module does not
 * reach into retrieval internals.
 */
public interface AiCatalogIndexPort {

    void ensureSnapshot(Map<UUID, Restaurant> activeRestaurants,
                        Map<UUID, MenuItem> activeMenuItemsById);
}
