package com.foodya.backend.application.usecases.ai;

import com.foodya.backend.application.dto.AiCatalogRebuildJob;
import com.foodya.backend.application.ports.out.AiCatalogIndexPort;
import com.foodya.backend.application.ports.out.AiCatalogRebuildLockPort;
import com.foodya.backend.application.ports.out.AsyncTaskPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * An administrative rebuild is accepted, not executed, on the caller's thread. These tests pin
 * that the trigger returns a job identifier immediately, that concurrent triggers do not
 * interleave, and that the worker lock is always released.
 */
class AiCatalogRebuildServiceTest {

    private AiCatalogIndexPort aiCatalogIndexPort;
    private AiCatalogRebuildLockPort lockPort;
    private AsyncTaskPort asyncTaskPort;
    private AiCatalogRebuildService service;

    @BeforeEach
    void setUp() {
        aiCatalogIndexPort = mock(AiCatalogIndexPort.class);
        lockPort = mock(AiCatalogRebuildLockPort.class);
        asyncTaskPort = mock(AsyncTaskPort.class);
        service = new AiCatalogRebuildService(aiCatalogIndexPort, lockPort, asyncTaskPort);
    }

    @Test
    void acceptedTriggerReturnsAJobIdAndHandsTheRebuildToTheWorker() {
        when(lockPort.tryAcquire(any(UUID.class))).thenReturn(true);

        AiCatalogRebuildJob job = service.requestRebuild();

        assertThat(job.jobId()).isNotNull();
        assertThat(job.alreadyRunning()).isFalse();
        verify(lockPort).tryAcquire(job.jobId());

        ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
        verify(asyncTaskPort).submit(task.capture());
        verifyNoInteractions(aiCatalogIndexPort);

        task.getValue().run();

        verify(aiCatalogIndexPort).rebuild();
        verify(lockPort).release(job.jobId());
    }

    @Test
    void concurrentTriggerNoOpsAndReportsTheRunningJob() {
        UUID runningJobId = UUID.randomUUID();
        when(lockPort.tryAcquire(any(UUID.class))).thenReturn(false);
        when(lockPort.currentJobId()).thenReturn(Optional.of(runningJobId));

        AiCatalogRebuildJob job = service.requestRebuild();

        assertThat(job.jobId()).isEqualTo(runningJobId);
        assertThat(job.alreadyRunning()).isTrue();
        verify(asyncTaskPort, never()).submit(any(Runnable.class));
        verifyNoInteractions(aiCatalogIndexPort);
        verify(lockPort, never()).release(any(UUID.class));
    }

    @Test
    void aFailingRebuildStillReleasesTheLock() {
        when(lockPort.tryAcquire(any(UUID.class))).thenReturn(true);
        doThrow(new IllegalStateException("embedding provider down")).when(aiCatalogIndexPort).rebuild();

        AiCatalogRebuildJob job = service.requestRebuild();
        ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
        verify(asyncTaskPort).submit(task.capture());

        task.getValue().run();

        verify(lockPort).release(job.jobId());
    }

    @Test
    void aRejectedSubmissionReleasesTheLockAndPropagates() {
        when(lockPort.tryAcquire(any(UUID.class))).thenReturn(true);
        doThrow(new IllegalStateException("executor shut down")).when(asyncTaskPort).submit(any(Runnable.class));

        assertThatThrownBy(service::requestRebuild).isInstanceOf(IllegalStateException.class);

        verify(lockPort).release(any(UUID.class));
    }
}
