package com.foodya.backend.application.ports.in;


import com.foodya.backend.application.dto.PaymentGatewayDtos.SePayTransfer;
import java.math.BigDecimal;

import java.util.UUID;

public interface PaymentUseCase {

    /** The amount in the IPN did not match the order. */
    String AMOUNT_MISMATCH = "AMOUNT_MISMATCH";

    record PaymentInitiation(UUID orderId, String paymentUrl, String transactionRef, BigDecimal amount) {}

    record PaymentCallbackResult(boolean verified, boolean success, UUID orderId,
                                 String transactionRef, String responseCode, String status) {}

    record PaymentStatusView(UUID orderId, String orderPaymentStatus, String transactionStatus,
                             String paymentMethod, String transactionRef) {}

    record PaymentRefundView(boolean refunded, String status, String message) {}

    /** Creates a transaction and returns the QR image URL or gateway redirect URL. */
    PaymentInitiation initiatePayment(UUID orderId, UUID customerUserId, String paymentMethod,
                                      String ipAddress, String returnUrl);

    /** Handles the gateway IPN callback (signature-verified, idempotent). */
    PaymentCallbackResult handleCallback(byte[] payload, String secret);

    record Checkout(String status, String url, long amount) {}
    Checkout checkout(String reference);

    enum TransferResult { UNAUTHORIZED, UNMATCHED, ACCEPTED }

    TransferResult handleSePay(byte[] body, String timestamp, String signature);

    /** Only for a trusted, server-side SePay transaction reader. Never bind a client request to this. */
    TransferResult reconcileSePay(SePayTransfer transfer);

    PaymentStatusView getPaymentStatus(UUID orderId, UUID customerUserId);

    /** Credits the confirmed online payment to the customer's Foodya wallet once. */
    PaymentRefundView refundOrder(UUID orderId, String actor, String reason);

    /**
     * Marks online payments that were started but never confirmed within {@code age} as failed.
     *
     * @return number of transactions expired
     */
    int expireStalePayments(java.time.Duration age);

    /**
     * Refunds completed payments whose order is already cancelled or failed (refund failed earlier,
     * or the money arrived after the order closed).
     *
     * @return number of transactions refunded
     */
    int retryPendingRefunds();
}
