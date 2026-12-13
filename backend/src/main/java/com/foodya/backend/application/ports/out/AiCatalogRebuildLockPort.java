package com.foodya.backend.application.ports.out;

import java.util.Optional;
import java.util.UUID;

/**
 * Cross-process rebuild lock. The winning trigger owns the job identifier until it releases;
 * every other trigger observes the running job instead of starting a second worker.
 */
public interface AiCatalogRebuildLockPort {

    boolean tryAcquire(UUID jobId);

    Optional<UUID> currentJobId();

    void release(UUID jobId);
}
