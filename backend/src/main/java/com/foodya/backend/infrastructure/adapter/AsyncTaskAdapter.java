package com.foodya.backend.infrastructure.adapter;

import com.foodya.backend.application.ports.out.AsyncTaskPort;

import java.util.concurrent.ExecutorService;

/**
 * Submits catalog maintenance to the dedicated single-thread rebuild worker.
 */
public class AsyncTaskAdapter implements AsyncTaskPort {

    private final ExecutorService executorService;

    public AsyncTaskAdapter(ExecutorService executorService) {
        this.executorService = executorService;
    }

    @Override
    public void submit(Runnable task) {
        executorService.submit(task);
    }
}
