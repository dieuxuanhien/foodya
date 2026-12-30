package com.foodya.backend.application.ports.in;

import com.foodya.backend.application.ports.out.WalletPort;
import java.util.UUID;

public interface PayoutUseCase {
    WalletPort.Withdrawal submit(UUID id, UUID actor);
    void runScheduled();
    boolean callback(byte[] body, String timestamp, String signature);
}
