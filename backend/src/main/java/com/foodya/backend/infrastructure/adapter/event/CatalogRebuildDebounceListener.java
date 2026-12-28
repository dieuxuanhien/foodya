package com.foodya.backend.infrastructure.adapter.event;

import com.foodya.backend.application.event.MenuItemChangedEvent;
import com.foodya.backend.application.usecases.ai.AiCatalogRebuildDebouncer;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Debounced trigger on menu item writes. A merchant editing ten prices in a row publishes ten
 * events; the debouncer collapses them into a single rebuild.
 */
@Component
public class CatalogRebuildDebounceListener {

    private final AiCatalogRebuildDebouncer debouncer;

    public CatalogRebuildDebounceListener(AiCatalogRebuildDebouncer debouncer) {
        this.debouncer = debouncer;
    }

    @EventListener
    public void onMenuItemChanged(MenuItemChangedEvent event) {
        debouncer.menuItemChanged();
    }
}
