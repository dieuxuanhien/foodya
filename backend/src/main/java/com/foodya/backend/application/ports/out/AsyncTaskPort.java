package com.foodya.backend.application.ports.out;

/**
 * Hands background work to the application's worker. The catalog rebuild must never run on a
 * request thread, so triggers submit here and return.
 */
public interface AsyncTaskPort {

    void submit(Runnable task);
}
