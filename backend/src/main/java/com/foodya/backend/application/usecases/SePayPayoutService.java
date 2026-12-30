package com.foodya.backend.application.usecases;

import com.foodya.backend.application.exception.ConflictException;
import com.foodya.backend.application.ports.in.NotificationUseCase;
import com.foodya.backend.application.ports.in.PayoutUseCase;
import com.foodya.backend.application.ports.out.*;
import com.foodya.backend.domain.value_objects.TransferEvidence;
import com.foodya.backend.domain.value_objects.UserRole;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;

public class SePayPayoutService implements PayoutUseCase {
    private static final Logger log = LoggerFactory.getLogger(SePayPayoutService.class);
    private final WalletPort wallets;
    private final PayoutJobsPort jobs;
    private final SePayPayoutPort bank;
    private final NotificationUseCase notifications;
    private final String mode;
    private final BigDecimal autoLimit;
    private final int retries;
    private final UUID actor;

    public SePayPayoutService(WalletPort wallets, PayoutJobsPort jobs, SePayPayoutPort bank,
                              NotificationUseCase notifications, String mode, BigDecimal autoLimit, int retries, UUID actor) {
        this.wallets = wallets;
        this.jobs = jobs;
        this.bank = bank;
        this.notifications = notifications;
        this.mode = mode;
        this.autoLimit = autoLimit;
        this.retries = retries;
        this.actor = actor;
    }

    @Override
    public synchronized WalletPort.Withdrawal submit(UUID id, UUID admin) {
        return process(id, admin, true);
    }

    private WalletPort.Withdrawal process(UUID id, UUID admin, boolean manual) {
        if (!Set.of("SEMI_AUTO", "AUTO").contains(mode)) throw new ConflictException("Sandbox payouts disabled");
        var request = jobs.withdrawal(id);
        if ("PAID".equals(request.status())) return request;
        if (!Set.of("MERCHANT","DRIVER").contains(request.ownerRole())
                || !Set.of("PENDING","PROCESSING").contains(request.status())
                || request.amount().compareTo(BigDecimal.valueOf(1000)) < 0
                || request.amount().compareTo(BigDecimal.valueOf(499000000)) > 0
                || request.amount().stripTrailingZeros().scale() > 0) {
            throw new ConflictException("Invalid sandbox payout");
        }
        if ("PENDING".equals(request.status())) {
            if (!manual && (admin == null || request.amount().compareTo(autoLimit) > 0)) return request;
            var route = bank.resolve(request);
            if (route.source().balance().compareTo(request.amount()) < 0) throw new ConflictException("Insufficient test funds");
            jobs.start(id, admin, route);
        }
        var job = jobs.claim(id, retries, manual);
        if (job == null) throw new ConflictException("This request is already running or belongs to a manual transfer");
        WalletPort.Withdrawal paid;
        try {
            UUID debit = job.debit();
            if (debit == null) {
                debit = bank.ensureTransfer(job.source(), job.reference(), request.amount(), false);
                jobs.record(id, debit, false);
            }
            UUID credit = job.credit();
            if (credit == null) {
                credit = bank.ensureTransfer(job.recipient(), job.reference(), request.amount(), true);
                jobs.record(id, credit, true);
            }
            var evidence = new TransferEvidence(request.bankCode(), request.accountNumber(), request.accountName(), request.amount());
            paid = wallets.payWithdrawal(id, "SEPAY-" + credit, "SePay Sandbox · " + debit + " → " + credit, evidence, job.actor());
        } finally {
            jobs.release(id);
        }
        try {
            notifications.notifyUser(paid.ownerUserId(), UserRole.valueOf("DRIVER".equals(paid.ownerRole()) ? "DELIVERY" : "MERCHANT"),
                    "WITHDRAWAL_PAID", "Đã rút tiền thử nghiệm", "SePay Sandbox đã ghi có " +
                    paid.amount().toPlainString() + " VND. Mã " + job.reference(), null);
        } catch (RuntimeException e) {
            log.warn("Payout recorded but notification failed for {}", id);
        }
        return paid;
    }

    @Override
    public synchronized void runScheduled() {
        if ("MANUAL".equals(mode)) return;
        for (var id : jobs.due(retries)) attempt(id);
        if ("AUTO".equals(mode) && actor != null) {
            wallets.listWithdrawals("PENDING", null).stream()
                    .filter(r -> Set.of("DRIVER","MERCHANT").contains(r.ownerRole()) && "TPB".equals(r.bankCode())
                            && r.amount().compareTo(autoLimit) <= 0)
                    .limit(10).forEach(r -> attempt(r.id()));
        }
    }

    private void attempt(UUID id) {
        try { process(id, actor, false); }
        catch (RuntimeException e) { log.warn("Sandbox payout {} requires reconciliation", id); }
    }

    @Override
    public boolean callback(byte[] body, String time, String signature) {
        return !"MANUAL".equals(mode) && bank.authenticate(body,time,signature) && jobs.acknowledge(body);
    }
}
