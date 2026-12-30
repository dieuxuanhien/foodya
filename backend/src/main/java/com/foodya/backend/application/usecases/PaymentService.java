package com.foodya.backend.application.usecases;

import com.foodya.backend.application.dto.PaymentGatewayDtos.SePayTransfer;
import com.foodya.backend.application.dto.PaymentGatewayDtos.PaymentInitRequest;
import com.foodya.backend.application.dto.PaymentGatewayDtos.PaymentInitResult;
import com.foodya.backend.application.dto.PaymentGatewayDtos.PaymentVerifyResult;
import com.foodya.backend.application.exception.ForbiddenException;
import com.foodya.backend.application.exception.NotFoundException;
import com.foodya.backend.application.exception.ValidationException;
import com.foodya.backend.application.ports.in.PaymentUseCase;
import com.foodya.backend.application.ports.out.OrderManagementPort;
import com.foodya.backend.application.ports.out.OrderPaymentPort;
import com.foodya.backend.application.ports.out.PaymentGatewayPort;
import com.foodya.backend.application.ports.out.PaymentTransactionPort;
import com.foodya.backend.application.ports.out.WalletPort;
import com.foodya.backend.application.ports.out.SePayPort;
import com.foodya.backend.application.ports.out.SePayReceiptPort;
import com.foodya.backend.application.ports.out.SePayReceiptPort.Verdict;
import com.foodya.backend.domain.entities.Order;
import com.foodya.backend.domain.entities.OrderPayment;
import com.foodya.backend.domain.entities.PaymentTransaction;
import com.foodya.backend.domain.value_objects.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * Online gateways confirm incoming payments. Refunds are Foodya credits, serialized with
 * the payment state for each order, including callbacks and background retries.
 */
public class PaymentService implements PaymentUseCase {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final OrderManagementPort orderManagementPort;
    private final OrderPaymentPort orderPaymentPort;
    private final PaymentTransactionPort paymentTransactionPort;
    private final PaymentGatewayPort paymentGatewayPort;
    private final WalletPort walletPort;
    private final SePayPort sePay;
    private final SePayReceiptPort receipts;

    public PaymentService(OrderManagementPort orderManagementPort,
                          OrderPaymentPort orderPaymentPort,
                          PaymentTransactionPort paymentTransactionPort,
                          PaymentGatewayPort paymentGatewayPort,
                          WalletPort walletPort, SePayPort sePay, SePayReceiptPort receipts) {
        this.sePay = sePay;
        this.receipts = receipts;
        this.orderManagementPort = orderManagementPort;
        this.orderPaymentPort = orderPaymentPort;
        this.paymentTransactionPort = paymentTransactionPort;
        this.paymentGatewayPort = paymentGatewayPort;
        this.walletPort = walletPort;
    }

    @Override
    public PaymentInitiation initiatePayment(UUID orderId, UUID customerUserId, String paymentMethod,
                                             String ipAddress, String returnUrl) {
        PaymentMethod method = parseMethod(paymentMethod);
        return paymentTransactionPort.withOrderLock(orderId, () ->
                initiate(requireOwnedOrder(orderId, customerUserId), method, ipAddress, null));
    }

    private PaymentInitiation initiate(Order order, PaymentMethod method, String ipAddress, String returnUrl) {
        if (!method.isOnlineGateway()) {
            throw new ValidationException("COD orders are paid on delivery",
                    Map.of("paymentMethod", "must be an online SePay method"));
        }
        if (order.getPaymentStatus() != PaymentStatus.UNPAID) {
            throw new ValidationException("order cannot be paid again", Map.of("paymentStatus", order.getPaymentStatus().name()));
        }
        if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != OrderStatus.ACCEPTED) {
            throw new ValidationException("order can no longer be paid online",
                    Map.of("status", order.getStatus().name()));
        }

        if (order.getTotalAmount().signum() <= 0 || order.getTotalAmount().stripTrailingZeros().scale() > 0) {
            throw new ValidationException("invalid VND payment amount", Map.of("amount", "must be positive whole VND"));
        }
        boolean transfer = method == PaymentMethod.SEPAY_QR;
        PaymentTransaction open = paymentTransactionPort.findLatestByOrderId(order.getId()).orElse(null);
        if (open != null && open.getGateway() == PaymentGateway.SEPAY
                && open.getStatus() == PaymentTransactionStatus.PROCESSING
                && open.getAmount() == order.getTotalAmount().longValueExact()) {
            if (transfer != open.getGatewayTxnRef().startsWith("FDO")) {
                throw new ValidationException("Another payment is already processing", Map.of("paymentMethod", "pending"));
            }
            return new PaymentInitiation(order.getId(), open.getPaymentUrl(), open.getGatewayTxnRef(), order.getTotalAmount());
        }
        PaymentInitResult result = transfer ? sePay.createQr(order.getTotalAmount(), false)
                : paymentGatewayPort.initiate(new PaymentInitRequest(
                        order.getId(), order.getOrderCode(), order.getTotalAmount(),
                        "Thanh toan don hang " + order.getOrderCode(), returnUrl, ipAddress, method.name()));

        PaymentTransaction txn = PaymentTransaction.create(order.getId(), method.toPersistedMethod(),
                PaymentGateway.SEPAY, result.transactionRef(),
                order.getTotalAmount().longValueExact(), returnUrl, ipAddress);
        txn.setTransactionDate(result.transactionDate());
        txn.markProcessing(result.paymentUrl());
        txn = paymentTransactionPort.save(txn);

        return new PaymentInitiation(order.getId(), txn.getPaymentUrl(), txn.getGatewayTxnRef(),
                order.getTotalAmount());
    }

    @Override
    public TransferResult handleSePay(byte[] body, String timestamp, String signature) {
        SePayTransfer transfer = sePay.verify(body, timestamp, signature).orElse(null);
        if (transfer == null) return TransferResult.UNAUTHORIZED;
        return applyTransfer(transfer);
    }

    @Override
    public TransferResult reconcileSePay(SePayTransfer transfer) {
        if (!sePay.enabled() || !transfer.eventId().startsWith("api:")) return TransferResult.UNAUTHORIZED;
        return applyTransfer(transfer);
    }

    private TransferResult applyTransfer(SePayTransfer transfer) {
        Verdict result = receipts.processOnce(transfer, () -> settleTransfer(transfer));
        return result == Verdict.PAID || result == Verdict.MATCHED || result == Verdict.TOPPED_UP
                ? TransferResult.ACCEPTED : TransferResult.UNMATCHED;
    }

    private Verdict settleTransfer(SePayTransfer transfer) {
        if (!transfer.incoming()) return Verdict.NOT_INCOMING;
        if (!transfer.expectedAccount()) return Verdict.WRONG_ACCOUNT;
        if (transfer.amount() == null || transfer.amount().signum() <= 0) return Verdict.WRONG_AMOUNT;
        String code = transfer.code();
        String event = transfer.eventId().substring(transfer.eventId().indexOf(':') + 1);
        if (code.matches("FDW[A-Z0-9]{7}")) {
            return walletPort.completeTopUp(code, transfer.amount(), event) ? Verdict.TOPPED_UP : Verdict.UNMATCHED;
        }
        if (!code.matches("FDO[A-Z0-9]{7}")) return Verdict.UNKNOWN_CODE;
        UUID orderId = paymentTransactionPort.findSePayOrderId(code).orElse(null);
        if (orderId == null) return Verdict.UNKNOWN_CODE;
        return paymentTransactionPort.withOrderLock(orderId, () -> {
            PaymentTransaction txn = paymentTransactionPort.findByGatewayTxnRef(code).orElseThrow();
            Order order = requireOrder(orderId);
            if (txn.getGateway() != PaymentGateway.SEPAY || txn.getStatus() != PaymentTransactionStatus.PROCESSING
                    || order.getPaymentStatus() != PaymentStatus.UNPAID) return Verdict.ALREADY_SETTLED;
            if (isClosed(order) || order.getStatus() == OrderStatus.DELIVERING
                    || order.getStatus() == OrderStatus.SUCCESS) return Verdict.CLOSED;
            if (transfer.amount().compareTo(BigDecimal.valueOf(txn.getAmount())) != 0
                    || transfer.amount().compareTo(order.getTotalAmount()) != 0) return Verdict.WRONG_AMOUNT;
            txn.complete(event, "SePay transfer confirmed");
            paymentTransactionPort.save(txn);
            syncOrderPayment(order, txn);
            return Verdict.PAID;
        });
    }

    @Override
    public PaymentCallbackResult handleCallback(byte[] payload, String secret) {
        PaymentVerifyResult verify = paymentGatewayPort.verifyCallback(payload, secret);
        String txnRef = verify.transactionRef();
        if (!verify.verified() || txnRef == null || txnRef.isBlank() || txnRef.matches("FD[OW][A-Z0-9]{7}")) {
            return new PaymentCallbackResult(false, false, null, txnRef, verify.responseCode(), null);
        }
        UUID orderId = paymentTransactionPort.findSePayOrderId(txnRef).orElse(null);
        if (orderId == null) return new PaymentCallbackResult(true, false, null, txnRef, verify.responseCode(), null);
        return paymentTransactionPort.withOrderLock(orderId, () -> handleOrderCallback(verify));
    }

    private PaymentCallbackResult handleOrderCallback(PaymentVerifyResult verify) {
        String txnRef = verify.transactionRef();
        // A previous IPN or the expiry job may have finished while we waited for the lock.
        PaymentTransaction txn = paymentTransactionPort.findByGatewayTxnRef(txnRef)
                .orElseThrow(() -> new NotFoundException("Payment transaction not found"));
        if (txn.getStatus() == PaymentTransactionStatus.COMPLETED || txn.getStatus() == PaymentTransactionStatus.REFUNDED) {
            return new PaymentCallbackResult(true, txn.getStatus() == PaymentTransactionStatus.COMPLETED,
                    txn.getOrderId(), txnRef, verify.responseCode(), txn.getStatus().name());
        }
        if (!verify.success()) {
            txn.fail("responseCode=" + verify.responseCode());
            paymentTransactionPort.save(txn);
            return new PaymentCallbackResult(true, false, txn.getOrderId(), txnRef,
                    verify.responseCode(), txn.getStatus().name());
        }

        BigDecimal expectedAmount = BigDecimal.valueOf(txn.getAmount());
        if (verify.amount() == null || verify.amount().compareTo(expectedAmount) != 0) {
            log.error("SePay amount mismatch for txnRef {}: expected {} but gateway reported {}",
                    txnRef, expectedAmount, verify.amount());
            return new PaymentCallbackResult(true, false, txn.getOrderId(), txnRef,
                    verify.responseCode(), AMOUNT_MISMATCH);
        }

        Order order = requireOrder(txn.getOrderId());
        if (order.getTotalAmount().compareTo(expectedAmount) != 0) {
            return new PaymentCallbackResult(true, false, txn.getOrderId(), txnRef, verify.responseCode(), AMOUNT_MISMATCH);
        }
        txn.complete(verify.transactionNo(), "responseCode=" + verify.responseCode());
        // A second real charge, or an online charge after COD pickup, must not replace the
        // order's original payment or change the driver's cash collection.
        boolean extraCharge = order.getPaymentStatus() != PaymentStatus.UNPAID
                || order.getStatus() == OrderStatus.DELIVERING || order.getStatus() == OrderStatus.SUCCESS;
        if (extraCharge || isClosed(order)) {
            refundTransaction(order, txn, "system",
                    extraCharge ? "Payment cannot be applied to order" : "Order closed before payment confirmed",
                    !extraCharge);
        } else {
            paymentTransactionPort.save(txn);
            syncOrderPayment(order, txn);
        }
        return new PaymentCallbackResult(true, txn.getStatus() == PaymentTransactionStatus.COMPLETED,
                txn.getOrderId(), txnRef, verify.responseCode(), txn.getStatus().name());
    }

    @Override
    public Checkout checkout(String reference) {
        if (!reference.matches("FDG[A-F0-9]{24}")) throw new NotFoundException("Unknown checkout");
        var txn = paymentTransactionPort.findByGatewayTxnRef(reference)
                .filter(t -> t.getGateway() == PaymentGateway.SEPAY)
                .orElseThrow(() -> new NotFoundException("Unknown checkout"));
        String url = null;
        String status = txn.getStatus().name();
        if (txn.getStatus() == PaymentTransactionStatus.PROCESSING) {
            var order = requireOrder(txn.getOrderId());
            if (order.getPaymentStatus() == PaymentStatus.UNPAID &&
                    (order.getStatus() == OrderStatus.PENDING || order.getStatus() == OrderStatus.ACCEPTED)
                    && txn.getPaymentUrl().startsWith("https://pay-sandbox.sepay.vn/v1/checkout?")) {
                url = txn.getPaymentUrl();
            } else status = "CANCELLED";
        }
        return new Checkout(status, url, txn.getAmount());
    }

    @Override
    public PaymentStatusView getPaymentStatus(UUID orderId, UUID customerUserId) {
        Order order = requireOwnedOrder(orderId, customerUserId);
        PaymentTransaction txn = paymentTransactionPort.findLatestByOrderId(orderId).orElse(null);
        return new PaymentStatusView(orderId, order.getPaymentStatus().name(),
                txn == null ? null : txn.getStatus().name(),
                order.getPaymentMethod().name(),
                txn == null ? null : txn.getGatewayTxnRef());
    }

    @Override
    public PaymentRefundView refundOrder(UUID orderId, String actor, String reason) {
        return paymentTransactionPort.withOrderLock(orderId, () -> {
            Order order = requireOrder(orderId);
            PaymentTransaction txn = paymentTransactionPort
                    .findLatestByOrderIdAndStatus(orderId, PaymentTransactionStatus.COMPLETED)
                    .orElse(null);
            if (txn == null) {
                PaymentTransaction latest = paymentTransactionPort.findLatestByOrderId(orderId).orElse(null);
                if (order.getPaymentStatus() == PaymentStatus.REFUNDED
                        || (latest != null && latest.getStatus() == PaymentTransactionStatus.REFUNDED)) {
                    return new PaymentRefundView(true, PaymentStatus.REFUNDED.name(), "already refunded");
                }
                return new PaymentRefundView(false, latest == null ? null : latest.getStatus().name(),
                        "no completed payment to refund");
            }
            if (!isClosed(order) && order.getStatus() != OrderStatus.SUCCESS) {
                return new PaymentRefundView(false, txn.getStatus().name(), "close the active order before refunding");
            }
            return refundTransaction(order, txn, actor, reason, true);
        });
    }

    @Override
    public int expireStalePayments(java.time.Duration age) {
        Instant cutoff = Instant.now().minus(age);
        int expired = 0;
        for (PaymentTransactionStatus status :
                new PaymentTransactionStatus[]{PaymentTransactionStatus.PENDING, PaymentTransactionStatus.PROCESSING}) {
            for (PaymentTransaction txn : paymentTransactionPort.findByStatusCreatedBefore(status, cutoff)) {
                try {
                    boolean changed = paymentTransactionPort.withOrderLock(txn.getOrderId(), () -> {
                        var current = paymentTransactionPort.findById(txn.getId()).orElse(null);
                        if (current == null || current.getStatus() != status) return false;
                        current.markExpired("expired after " + age.toMinutes() + " minutes without confirmation");
                        paymentTransactionPort.save(current);
                        return true;
                    });
                    if (changed) expired++;
                } catch (RuntimeException ex) {
                    log.warn("Could not expire payment transaction {}", txn.getId(), ex);
                }
            }
        }
        return expired;
    }

    @Override
    public int retryPendingRefunds() {
        int refunded = 0;
        for (PaymentTransaction txn : paymentTransactionPort.findCompletedForClosedOrders()) {
            try {
                boolean credited = paymentTransactionPort.withOrderLock(txn.getOrderId(), () -> {
                    var current = paymentTransactionPort.findById(txn.getId()).orElse(null);
                    if (current == null || current.getStatus() != PaymentTransactionStatus.COMPLETED) return false;
                    Order order = requireOrder(current.getOrderId());
                    if (!isClosed(order)) return false;
                    return refundTransaction(order, current, "system", "Order closed", true).refunded();
                });
                if (credited) refunded++;
            } catch (RuntimeException ex) {
                log.warn("Refund retry failed for transaction {}", txn.getId(), ex);
            }
        }
        return refunded;
    }

    private PaymentRefundView refundTransaction(Order order, PaymentTransaction txn, String actor, String reason,
                                                boolean appliesToOrder) {
        if (txn.getStatus() != PaymentTransactionStatus.COMPLETED || !order.getId().equals(txn.getOrderId())
                || (txn.getGateway() != PaymentGateway.LEGACY_ONLINE && txn.getGateway() != PaymentGateway.SEPAY)
                || txn.getAmount() <= 0 || !"VND".equals(txn.getCurrency())) {
            throw new ValidationException("invalid refund source", Map.of("payment", "expected a confirmed VND payment"));
        }
        walletPort.creditCustomerRefund(order.getCustomerUserId(), order.getId(), txn.getId(),
                BigDecimal.valueOf(txn.getAmount()), actor, reason);
        txn.refund();
        paymentTransactionPort.save(txn);
        if (appliesToOrder) syncOrderPayment(order, txn);
        return new PaymentRefundView(true, txn.getStatus().name(), "credited to customer wallet");
    }

    private static boolean isClosed(Order order) {
        return order.getStatus() == OrderStatus.CANCELLED || order.getStatus() == OrderStatus.FAILED;
    }

    private void syncOrderPayment(Order order, PaymentTransaction txn) {
        boolean refunded = txn.getStatus() == PaymentTransactionStatus.REFUNDED;
        if (order.getPaymentStatus() == PaymentStatus.UNPAID) {
            order.setPaymentMethod(txn.getPaymentMethod());
            order.markOnlinePaid();
        }
        if (refunded && order.getPaymentStatus() == PaymentStatus.PAID) order.markRefunded();
        orderManagementPort.save(order);

        OrderPayment payment = orderPaymentPort.findByOrderId(order.getId()).orElseGet(OrderPayment::new);
        payment.setOrderId(order.getId());
        payment.setPaymentMethod(txn.getPaymentMethod());
        payment.setAmount(BigDecimal.valueOf(txn.getAmount()));
        if (payment.getPaidAt() == null && txn.getCompletedAt() != null) {
            payment.setPaidAt(txn.getCompletedAt().atOffset(java.time.ZoneOffset.UTC));
        }
        payment.setExternalRef(txn.getGatewayTxnNo() != null ? txn.getGatewayTxnNo() : txn.getGatewayTxnRef());
        payment.setPaymentStatus(order.getPaymentStatus());
        orderPaymentPort.save(payment);
    }

    private Order requireOrder(UUID orderId) {
        return orderManagementPort.findById(orderId).orElseThrow(() -> new NotFoundException("Order not found"));
    }

    private Order requireOwnedOrder(UUID orderId, UUID customerUserId) {
        Order order = requireOrder(orderId);
        if (!order.getCustomerUserId().equals(customerUserId)) {
            throw new ForbiddenException("order does not belong to customer");
        }
        return order;
    }

    private static PaymentMethod parseMethod(String raw) {
        try {
            return PaymentMethod.valueOf(raw == null ? "" : raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new ValidationException("unsupported payment method",
                    Map.of("paymentMethod", "unsupported payment method"));
        }
    }

    static OffsetDateTime now() {
        return OffsetDateTime.now();
    }
}
