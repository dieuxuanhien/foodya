package com.foodya.backend.application.usecases.ai;

import com.foodya.backend.application.ports.in.AiCatalogRebuildUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Coalesces a burst of menu item writes into one rebuild. Every write cancels the pending
 * trigger and schedules a fresh one; only the last write in the burst is acted on once the
 * quiet period elapses.
 */
public class AiCatalogRebuildDebouncer {

    private static final Logger log = LoggerFactory.getLogger(AiCatalogRebuildDebouncer.class);

    private final AiCatalogRebuildUseCase aiCatalogRebuildUseCase;
    private final ScheduledExecutorService scheduler;
    private final long debounceMillis;

    private ScheduledFuture<?> pending;

    public AiCatalogRebuildDebouncer(AiCatalogRebuildUseCase aiCatalogRebuildUseCase,
                                     ScheduledExecutorService scheduler,
                                     long debounceMillis) {
        this.aiCatalogRebuildUseCase = aiCatalogRebuildUseCase;
        this.scheduler = scheduler;
        this.debounceMillis = debounceMillis;
    }

    public synchronized void menuItemChanged() {
        if (pending != null) {
            pending.cancel(false);
        }
        pending = scheduler.schedule(this::trigger, debounceMillis, TimeUnit.MILLISECONDS);
    }

    private void trigger() {
        synchronized (this) {
            pending = null;
        }
        try {
            aiCatalogRebuildUseCase.requestRebuild();
        } catch (RuntimeException ex) {
            log.error("Debounced catalog rebuild trigger failed", ex);
        }
    }
}
