package com.foodya.backend.application.ports.out;

import com.foodya.backend.application.dto.PaymentGatewayDtos.SePayTransfer;
import com.foodya.backend.application.dto.PaymentGatewayDtos.PaymentInitResult;

import java.math.BigDecimal;
import java.util.Optional;

public interface SePayPort {
    boolean enabled();
    PaymentInitResult createQr(BigDecimal amount, boolean wallet);
    Optional<SePayTransfer> verify(byte[] body, String timestamp, String signature);
}
