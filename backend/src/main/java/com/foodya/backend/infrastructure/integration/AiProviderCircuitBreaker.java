package com.foodya.backend.infrastructure.integration;

import java.time.Clock;

/**
 * Simple consecutive-failure circuit breaker in front of the AI provider. Once the failure
 * threshold is reached the breaker opens for a cooldown window and calls fail fast instead of
 * waiting on a provider that is down or out of quota (NFR16); after the cooldown a single
 * trial request is allowed through.
 */
public class AiProviderCircuitBreaker {

    private final int failureThreshold;
    private final long openMillis;
    private final Clock clock;

    private int consecutiveFailures;
    private long openedAtMillis = -1L;

    public AiProviderCircuitBreaker(int failureThreshold, long openMillis) {
        this(failureThreshold, openMillis, Clock.systemUTC());
    }

    AiProviderCircuitBreaker(int failureThreshold, long openMillis, Clock clock) {
        this.failureThreshold = failureThreshold;
        this.openMillis = openMillis;
        this.clock = clock;
    }

    public synchronized boolean allowRequest() {
        if (openedAtMillis < 0) {
            return true;
        }
        if (clock.millis() - openedAtMillis >= openMillis) {
            // Cooldown elapsed: allow one trial. A failure re-opens immediately.
            openedAtMillis = -1L;
            consecutiveFailures = 0;
            return true;
        }
        return false;
    }

    public synchronized void recordSuccess() {
        consecutiveFailures = 0;
        openedAtMillis = -1L;
    }

    public synchronized void recordFailure() {
        consecutiveFailures++;
        if (consecutiveFailures >= failureThreshold) {
            openedAtMillis = clock.millis();
        }
    }

    /**
     * Quota exhaustion trips the breaker immediately: retrying a depleted quota in-request only
     * burns the customer's latency budget.
     */
    public synchronized void recordQuotaExhausted() {
        consecutiveFailures = failureThreshold;
        openedAtMillis = clock.millis();
    }

    public synchronized boolean isOpen() {
        return openedAtMillis >= 0 && clock.millis() - openedAtMillis < openMillis;
    }
}
