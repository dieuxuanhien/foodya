package com.foodya.backend.application.ports.out;

import java.util.UUID;

/**
 * Signals that the catalog changed in a way that may affect the embedded snapshot. The signal
 * is fire-and-forget; the rebuild itself is debounced and asynchronous.
 */
public interface CatalogChangeEventPort {

    void menuItemChanged(UUID menuItemId);
}
