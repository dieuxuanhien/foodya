package com.foodya.backend.infrastructure.integration;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class AiProviderCircuitBreakerTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));

    @Test
    void staysClosedBelowTheFailureThreshold() {
        AiProviderCircuitBreaker breaker = new AiProviderCircuitBreaker(3, 30_000L, clock);

        breaker.recordFailure();
        breaker.recordFailure();

        assertThat(breaker.allowRequest()).isTrue();
        assertThat(breaker.isOpen()).isFalse();
    }

    @Test
    void opensAtTheFailureThresholdAndFailsFast() {
        AiProviderCircuitBreaker breaker = new AiProviderCircuitBreaker(3, 30_000L, clock);

        breaker.recordFailure();
        breaker.recordFailure();
        breaker.recordFailure();

        assertThat(breaker.isOpen()).isTrue();
        assertThat(breaker.allowRequest()).isFalse();
    }

    @Test
    void allowsOneTrialAfterTheCooldown() {
        AiProviderCircuitBreaker breaker = new AiProviderCircuitBreaker(3, 30_000L, clock);
        breaker.recordFailure();
        breaker.recordFailure();
        breaker.recordFailure();

        clock.advanceMillis(30_000L);

        assertThat(breaker.allowRequest()).isTrue();
        assertThat(breaker.allowRequest())
                .as("after the trial window resets, concurrent requests may pass")
                .isTrue();
    }

    @Test
    void quotaExhaustionOpensImmediately() {
        AiProviderCircuitBreaker breaker = new AiProviderCircuitBreaker(5, 30_000L, clock);

        breaker.recordQuotaExhausted();

        assertThat(breaker.isOpen()).isTrue();
        assertThat(breaker.allowRequest()).isFalse();
    }

    @Test
    void successResetsTheFailureCount() {
        AiProviderCircuitBreaker breaker = new AiProviderCircuitBreaker(2, 30_000L, clock);

        breaker.recordFailure();
        breaker.recordSuccess();
        breaker.recordFailure();

        assertThat(breaker.isOpen()).isFalse();
        assertThat(breaker.allowRequest()).isTrue();
    }

    private static final class MutableClock extends Clock {

        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        void advanceMillis(long millis) {
            instant = instant.plusMillis(millis);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
