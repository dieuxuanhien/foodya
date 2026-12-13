package com.foodya.backend.application.event;

import java.util.UUID;

/**
 * Published when a menu item is created, updated, availability-toggled or soft-deleted. The
 * catalog rebuild listener debounces these, so a burst of edits becomes one rebuild.
 */
public record MenuItemChangedEvent(UUID menuItemId) {
}
