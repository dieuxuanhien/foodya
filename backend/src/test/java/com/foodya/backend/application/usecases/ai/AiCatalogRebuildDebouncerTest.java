package com.foodya.backend.application.usecases.ai;

import com.foodya.backend.application.dto.AiCatalogRebuildJob;
import com.foodya.backend.application.ports.in.AiCatalogRebuildUseCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A merchant editing several prices in a row must produce one rebuild, not one per edit. The
 * debouncer cancels the pending trigger on every new menu item write and schedules a fresh one,
 * so only the last write in a burst fires.
 */
class AiCatalogRebuildDebouncerTest {

    private final AiCatalogRebuildUseCase rebuildUseCase = mock(AiCatalogRebuildUseCase.class);
    private final ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
    private final List<Runnable> scheduledTasks = new ArrayList<>();
    private final List<ScheduledFuture<?>> scheduledFutures = new ArrayList<>();

    private AiCatalogRebuildDebouncer debouncer;

    @BeforeEach
    void setUp() {
        when(scheduler.schedule(any(Runnable.class), anyLong(), any(TimeUnit.class)))
                .thenAnswer(invocation -> {
                    scheduledTasks.add(invocation.getArgument(0));
                    ScheduledFuture<?> future = mock(ScheduledFuture.class);
                    scheduledFutures.add(future);
                    return future;
                });
        when(rebuildUseCase.requestRebuild())
                .thenReturn(new AiCatalogRebuildJob(UUID.randomUUID(), false));
        debouncer = new AiCatalogRebuildDebouncer(rebuildUseCase, scheduler, 60_000L);
    }

    @Test
    void aBurstOfEditsCollapsesIntoOneRebuild() {
        for (int i = 0; i < 10; i++) {
            debouncer.menuItemChanged();
        }

        assertThat(scheduledTasks).hasSize(10);
        for (int i = 0; i < 9; i++) {
            verify(scheduledFutures.get(i)).cancel(false);
        }
        verify(scheduledFutures.get(9), never()).cancel(false);

        scheduledTasks.get(scheduledTasks.size() - 1).run();

        verify(rebuildUseCase, times(1)).requestRebuild();
    }

    @Test
    void waitsForTheConfiguredQuietPeriodBeforeRebuilding() {
        debouncer.menuItemChanged();

        verify(scheduler).schedule(any(Runnable.class), eq(60_000L), eq(TimeUnit.MILLISECONDS));
    }

    @Test
    void aFailedRebuildDoesNotEscapeTheScheduledTask() {
        doThrow(new IllegalStateException("provider down")).when(rebuildUseCase).requestRebuild();
        debouncer.menuItemChanged();

        Runnable trigger = scheduledTasks.get(0);

        assertThatCode(trigger::run).doesNotThrowAnyException();
    }
}
