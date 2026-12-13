package com.foodya.backend.application.usecases.ai;

import com.foodya.backend.application.dto.AiCatalogRebuildJob;
import com.foodya.backend.application.ports.in.AiCatalogRebuildUseCase;
import com.foodya.backend.application.ports.out.AiCatalogIndexPort;
import com.foodya.backend.application.ports.out.AiCatalogRebuildLockPort;
import com.foodya.backend.application.ports.out.AsyncTaskPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;

/**
 * Accepts a rebuild trigger and defers the work to the catalog worker.
 *
 * <p>The caller never waits for the index: this method acquires the cross-process lock, submits
 * the rebuild, and returns a job identifier. A trigger that loses the lock returns the identifier
 * of the rebuild already in flight, so concurrent triggers no-op rather than interleave.
 */
public class AiCatalogRebuildService implements AiCatalogRebuildUseCase {

    private static final Logger log = LoggerFactory.getLogger(AiCatalogRebuildService.class);

    private final AiCatalogIndexPort aiCatalogIndexPort;
    private final AiCatalogRebuildLockPort aiCatalogRebuildLockPort;
    private final AsyncTaskPort asyncTaskPort;

    public AiCatalogRebuildService(AiCatalogIndexPort aiCatalogIndexPort,
                                   AiCatalogRebuildLockPort aiCatalogRebuildLockPort,
                                   AsyncTaskPort asyncTaskPort) {
        this.aiCatalogIndexPort = aiCatalogIndexPort;
        this.aiCatalogRebuildLockPort = aiCatalogRebuildLockPort;
        this.asyncTaskPort = asyncTaskPort;
    }

    @Override
    public AiCatalogRebuildJob requestRebuild() {
        UUID jobId = UUID.randomUUID();
        if (!aiCatalogRebuildLockPort.tryAcquire(jobId)) {
            UUID runningJobId = aiCatalogRebuildLockPort.currentJobId().orElse(jobId);
            return new AiCatalogRebuildJob(runningJobId, true);
        }

        try {
            asyncTaskPort.submit(() -> runRebuild(jobId));
        } catch (RuntimeException ex) {
            aiCatalogRebuildLockPort.release(jobId);
            throw ex;
        }
        return new AiCatalogRebuildJob(jobId, false);
    }

    private void runRebuild(UUID jobId) {
        try {
            aiCatalogIndexPort.rebuild();
        } catch (RuntimeException ex) {
            log.error("Catalog rebuild job {} failed", jobId, ex);
        } finally {
            aiCatalogRebuildLockPort.release(jobId);
        }
    }
}
