package com.foodya.backend.application.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** DTOs exchanged with the payment gateway port (kept framework-free). */
public final class PaymentGatewayDtos {

    private PaymentGatewayDtos() {}

    public record PaymentInitRequest(
            UUID orderId,
            String orderCode,
            BigDecimal amount,
            String orderInfo,
            String returnUrl,
            String ipAddress,
            String paymentMethod
    ) {}

    /** {@code transactionDate} is optional for sandbox checkout. */
    public record PaymentInitResult(String paymentUrl, String transactionRef, String transactionDate) {}

    /** Server-side observation from a verified webhook or authenticated sandbox transaction lookup. */
    public record SePayTransfer(String eventId, String code, String reference, String bookedAt, BigDecimal amount,
                                boolean incoming, boolean expectedAccount) {}

    public record PaymentVerifyResult(boolean verified, boolean success, String transactionRef,
                                      String transactionNo, String responseCode, BigDecimal amount,
                                      String bankCode) {}
}
