package com.foodya.backend.infrastructure.scheduling;

import com.foodya.backend.application.ports.in.PayoutUseCase;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class SePayPayoutScheduler {
    private final PayoutUseCase payouts;
    public SePayPayoutScheduler(PayoutUseCase payouts) { this.payouts = payouts; }

    @Scheduled(fixedDelayString="${foodya.payout.interval-ms:15000}", initialDelayString="${foodya.payout.interval-ms:15000}")
    public void reconcile() { payouts.runScheduled(); }
}
