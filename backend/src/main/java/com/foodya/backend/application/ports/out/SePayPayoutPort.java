package com.foodya.backend.application.ports.out;

import java.math.BigDecimal;
import java.util.UUID;

public interface SePayPayoutPort {
    record Bank(UUID id, String number, String holder, BigDecimal balance) {}
    record Route(Bank source, Bank recipient) {}
    Route resolve(WalletPort.Withdrawal request);
    UUID ensureTransfer(UUID bank, String reference, BigDecimal amount, boolean incoming);
    boolean authenticate(byte[] content, String time, String signature);
}
