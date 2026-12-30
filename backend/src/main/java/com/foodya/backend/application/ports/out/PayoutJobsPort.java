package com.foodya.backend.application.ports.out;

import java.util.List;
import java.util.UUID;

public interface PayoutJobsPort {
    record Job(UUID id, UUID source, UUID recipient, UUID actor, String reference, UUID debit, UUID credit) {}
    WalletPort.Withdrawal withdrawal(UUID id);
    void start(UUID id, UUID actor, SePayPayoutPort.Route route);
    Job claim(UUID id, int limit, boolean manual);
    void record(UUID id, UUID transaction, boolean incoming);
    void release(UUID id);
    List<UUID> due(int limit);
    boolean acknowledge(byte[] body);
}
