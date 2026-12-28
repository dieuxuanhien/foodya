package com.foodya.backend.application.dto;

import java.util.UUID;

/**
 * Outcome of an administrative rebuild trigger. A trigger is accepted, not executed: the rebuild
 * runs on the catalog worker and the caller receives this identifier immediately.
 *
 * @param jobId          the rebuild job identifier; when {@code alreadyRunning} is true this is the
 *                       identifier of the rebuild that is currently holding the lock
 * @param alreadyRunning true when this trigger coalesced into an in-flight rebuild
 */
public record AiCatalogRebuildJob(UUID jobId, boolean alreadyRunning) {
}
