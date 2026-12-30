package com.foodya.backend.application.usecases;

import com.foodya.backend.application.dto.PaymentGatewayDtos.*;
import com.foodya.backend.application.exception.ForbiddenException;
import com.foodya.backend.application.exception.ValidationException;
import com.foodya.backend.application.ports.in.PaymentUseCase;
import com.foodya.backend.application.ports.out.OrderManagementPort;
import com.foodya.backend.application.ports.out.OrderPaymentPort;
import com.foodya.backend.application.ports.out.PaymentGatewayPort;
import com.foodya.backend.application.ports.out.PaymentTransactionPort;
import com.foodya.backend.application.ports.out.WalletPort;
import com.foodya.backend.domain.entities.Order;
import com.foodya.backend.domain.entities.OrderPayment;
import com.foodya.backend.domain.entities.PaymentTransaction;
import com.foodya.backend.domain.value_objects.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class PaymentServiceTest {

    private OrderManagementPort orderManagementPort;
    private OrderPaymentPort orderPaymentPort;
    private PaymentTransactionPort transactionPort;
    private PaymentGatewayPort gatewayPort;
    private WalletPort walletPort;
    private PaymentService service;

    private Order order;
    private final UUID customerId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        orderManagementPort = mock(OrderManagementPort.class);
        orderPaymentPort = mock(OrderPaymentPort.class);
        transactionPort = mock(PaymentTransactionPort.class);
        gatewayPort = mock(PaymentGatewayPort.class);
        walletPort = mock(WalletPort.class);
        when(transactionPort.withOrderLock(any(), any())).thenAnswer(inv ->
                inv.getArgument(1, java.util.function.Supplier.class).get());
        service = new PaymentService(orderManagementPort, orderPaymentPort, transactionPort, gatewayPort, walletPort,
                mock(com.foodya.backend.application.ports.out.SePayPort.class),
                mock(com.foodya.backend.application.ports.out.SePayReceiptPort.class));

        order = Order.builder()
                .orderCode("ORD-1")
                .customerUserId(customerId)
                .status(OrderStatus.PENDING)
                .paymentMethod(PaymentMethod.COD)
                .paymentStatus(PaymentStatus.UNPAID)
                .totalAmount(new BigDecimal("65000"))
                .build();
        order.setId(UUID.randomUUID());
        when(orderManagementPort.findById(order.getId())).thenReturn(Optional.of(order));
        when(transactionPort.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(orderPaymentPort.findByOrderId(any())).thenReturn(Optional.empty());
        when(gatewayPort.initiate(any())).thenReturn(
                new PaymentInitResult("https://pay?x=1", "ORD-1-abcd1234", null));
    }

    @Test
    void initiateCreatesProcessingTransactionForOwnedOrder() {
        PaymentUseCase.PaymentInitiation result = service.initiatePayment(
                order.getId(), customerId, "SEPAY", "1.2.3.4", null);

        assertThat(result.paymentUrl()).isEqualTo("https://pay?x=1");
        verify(transactionPort).save(argThat(t ->
                t.getStatus() == PaymentTransactionStatus.PROCESSING
                        && t.getPaymentMethod() == PaymentMethod.SEPAY
                        && t.getGatewayTxnRef().equals("ORD-1-abcd1234")));
    }

    @Test
    void initiateRejectsCodAndForeignOrders() {
        assertThatThrownBy(() -> service.initiatePayment(order.getId(), customerId, "COD", "1.2.3.4", null))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.initiatePayment(order.getId(), UUID.randomUUID(), "SEPAY", "1.2.3.4", null))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void successfulCallbackMarksTransactionAndOrderPaid() {
        PaymentTransaction txn = PaymentTransaction.create(order.getId(), PaymentMethod.SEPAY,
                PaymentGateway.SEPAY, "ORD-1-abcd1234", 65000, null, null);
        when(transactionPort.findSePayOrderId("ORD-1-abcd1234")).thenReturn(Optional.of(txn.getOrderId()));
        when(transactionPort.findByGatewayTxnRef("ORD-1-abcd1234")).thenReturn(Optional.of(txn));
        when(gatewayPort.verifyCallback(any(), any())).thenReturn(new PaymentVerifyResult(
                true, true, "ORD-1-abcd1234", "123456", "00", new BigDecimal("65000"), "NCB"));

        PaymentUseCase.PaymentCallbackResult result = service.handleCallback(new byte[0], "fixture");

        assertThat(result.success()).isTrue();
        assertThat(txn.getStatus()).isEqualTo(PaymentTransactionStatus.COMPLETED);
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(order.getPaymentMethod()).isEqualTo(PaymentMethod.SEPAY);
        verify(orderPaymentPort).save(argThat(p -> p.getPaymentStatus() == PaymentStatus.PAID));
    }

    @Test
    void duplicateCallbackIsIdempotent() {
        PaymentTransaction txn = PaymentTransaction.create(order.getId(), PaymentMethod.SEPAY,
                PaymentGateway.SEPAY, "REF-1", 65000, null, null);
        txn.complete("123", "ok");
        when(transactionPort.findSePayOrderId("REF-1")).thenReturn(Optional.of(txn.getOrderId()));
        when(transactionPort.findByGatewayTxnRef("REF-1")).thenReturn(Optional.of(txn));
        when(gatewayPort.verifyCallback(any(), any())).thenReturn(new PaymentVerifyResult(
                true, true, "REF-1", "123", "00", new BigDecimal("65000"), "NCB"));

        service.handleCallback(new byte[0], "fixture");

        verify(transactionPort, never()).save(any());
        verify(orderManagementPort, never()).save(any());
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.UNPAID);
    }

    @Test
    void failedResponseCodeMarksTransactionFailed() {
        PaymentTransaction txn = PaymentTransaction.create(order.getId(), PaymentMethod.SEPAY,
                PaymentGateway.SEPAY, "REF-2", 65000, null, null);
        when(transactionPort.findSePayOrderId("REF-2")).thenReturn(Optional.of(txn.getOrderId()));
        when(transactionPort.findByGatewayTxnRef("REF-2")).thenReturn(Optional.of(txn));
        when(gatewayPort.verifyCallback(any(), any())).thenReturn(new PaymentVerifyResult(
                true, false, "REF-2", null, "24", new BigDecimal("65000"), null));

        PaymentUseCase.PaymentCallbackResult result = service.handleCallback(new byte[0], "fixture");

        assertThat(result.success()).isFalse();
        assertThat(txn.getStatus()).isEqualTo(PaymentTransactionStatus.FAILED);
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.UNPAID);
    }

    @Test
    void badSignatureIsRejectedWithoutTouchingState() {
        when(gatewayPort.verifyCallback(any(), any())).thenReturn(new PaymentVerifyResult(
                false, false, "REF-3", null, "00", null, null));

        PaymentUseCase.PaymentCallbackResult result = service.handleCallback(new byte[0], "fixture");

        assertThat(result.verified()).isFalse();
        verify(transactionPort, never()).save(any());
        verify(orderManagementPort, never()).save(any());
    }

    @Test
    void amountMismatchIsRejectedAndReportedToTheGateway() {
        PaymentTransaction txn = PaymentTransaction.create(order.getId(), PaymentMethod.SEPAY,
                PaymentGateway.SEPAY, "REF-AMT", 65000, null, null);
        when(transactionPort.findSePayOrderId("REF-AMT")).thenReturn(Optional.of(txn.getOrderId()));
        when(transactionPort.findByGatewayTxnRef("REF-AMT")).thenReturn(Optional.of(txn));
        // gateway reports a smaller amount than the order total
        when(gatewayPort.verifyCallback(any(), any())).thenReturn(new PaymentVerifyResult(
                true, true, "REF-AMT", "123", "00", new BigDecimal("1000"), "NCB"));

        PaymentUseCase.PaymentCallbackResult result = service.handleCallback(new byte[0], "fixture");

        assertThat(result.success()).isFalse();
        assertThat(result.status()).isEqualTo(PaymentUseCase.AMOUNT_MISMATCH);
        assertThat(txn.getStatus()).isEqualTo(PaymentTransactionStatus.PENDING); // untouched
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.UNPAID);
    }

    @Test
    void paymentArrivingAfterCancellationIsCreditedToCustomerWallet() {
        Order cancelled = Order.builder()
                .orderCode("ORD-CANCELLED")
                .customerUserId(customerId)
                .status(OrderStatus.CANCELLED)
                .paymentMethod(PaymentMethod.SEPAY)
                .paymentStatus(PaymentStatus.UNPAID)
                .totalAmount(new BigDecimal("65000"))
                .build();
        cancelled.setId(UUID.randomUUID());
        when(orderManagementPort.findById(cancelled.getId())).thenReturn(Optional.of(cancelled));

        PaymentTransaction txn = PaymentTransaction.create(cancelled.getId(), PaymentMethod.SEPAY,
                PaymentGateway.SEPAY, "REF-LATE", 65000, null, null);
        txn.setTransactionDate("20261104120000");
        when(transactionPort.findSePayOrderId("REF-LATE")).thenReturn(Optional.of(txn.getOrderId()));
        when(transactionPort.findByGatewayTxnRef("REF-LATE")).thenReturn(Optional.of(txn));
        when(gatewayPort.verifyCallback(any(), any())).thenReturn(new PaymentVerifyResult(
                true, true, "REF-LATE", "123", "00", new BigDecimal("65000"), "NCB"));

        PaymentUseCase.PaymentCallbackResult result = service.handleCallback(new byte[0], "fixture");

        assertThat(result.success()).isFalse();
        assertThat(txn.getStatus()).isEqualTo(PaymentTransactionStatus.REFUNDED);
        assertThat(cancelled.getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
        verify(walletPort).creditCustomerRefund(eq(customerId), eq(cancelled.getId()), eq(txn.getId()),
                eq(BigDecimal.valueOf(65000)), eq("system"), anyString());
    }

    @Test
    void refundOrderMarksTransactionAndOrderRefunded() {
        order.setPaymentMethod(PaymentMethod.SEPAY);
        order.setPaymentStatus(PaymentStatus.PAID);
        order.setStatus(OrderStatus.CANCELLED);

        PaymentTransaction txn = PaymentTransaction.create(order.getId(), PaymentMethod.SEPAY,
                PaymentGateway.SEPAY, "REF-OK", 65000, null, null);
        txn.complete("123", "ok");
        when(transactionPort.findLatestByOrderIdAndStatus(order.getId(), PaymentTransactionStatus.COMPLETED))
                .thenReturn(Optional.of(txn));

        PaymentUseCase.PaymentRefundView view = service.refundOrder(order.getId(), "admin", "test");

        assertThat(view.refunded()).isTrue();
        verify(walletPort).creditCustomerRefund(customerId, order.getId(), txn.getId(),
                BigDecimal.valueOf(65000), "admin", "test");
        assertThat(txn.getStatus()).isEqualTo(PaymentTransactionStatus.REFUNDED);
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void refundIsIdempotentWhenAlreadyRefunded() {
        PaymentTransaction txn = PaymentTransaction.create(order.getId(), PaymentMethod.SEPAY,
                PaymentGateway.SEPAY, "REF-DONE", 65000, null, null);
        txn.complete("123", "ok");
        txn.refund();
        when(transactionPort.findLatestByOrderIdAndStatus(order.getId(), PaymentTransactionStatus.COMPLETED))
                .thenReturn(Optional.empty());
        when(transactionPort.findLatestByOrderId(order.getId())).thenReturn(Optional.of(txn));

        PaymentUseCase.PaymentRefundView view = service.refundOrder(order.getId(), "admin", "again");

        assertThat(view.refunded()).isTrue();
    }

    @Test
    void walletRefundFailureLeavesTransactionCompletedForRetry() {
        order.setPaymentMethod(PaymentMethod.SEPAY);
        order.setStatus(OrderStatus.CANCELLED);
        order.setPaymentStatus(PaymentStatus.PAID);
        PaymentTransaction txn = PaymentTransaction.create(order.getId(), PaymentMethod.SEPAY,
                PaymentGateway.SEPAY, "REF-FAIL", 65000, null, null);
        txn.complete("123", "ok");
        when(transactionPort.findLatestByOrderIdAndStatus(order.getId(), PaymentTransactionStatus.COMPLETED))
                .thenReturn(Optional.of(txn));

        doThrow(new IllegalStateException("wallet unavailable")).when(walletPort)
                .creditCustomerRefund(any(), any(), any(), any(), any(), any());
        assertThatThrownBy(() -> service.refundOrder(order.getId(), "admin", "test"))
                .isInstanceOf(IllegalStateException.class);
        assertThat(txn.getStatus()).isEqualTo(PaymentTransactionStatus.COMPLETED);
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
    }

    @Test
    void expireStalePaymentsFailsUnconfirmedTransactions() {
        PaymentTransaction stale = PaymentTransaction.create(order.getId(), PaymentMethod.SEPAY,
                PaymentGateway.SEPAY, "REF-STALE", 65000, null, null);
        stale.markProcessing("https://pay");
        when(transactionPort.findById(stale.getId())).thenReturn(Optional.of(stale));
        when(transactionPort.findByStatusCreatedBefore(eq(PaymentTransactionStatus.PROCESSING),
                org.mockito.ArgumentMatchers.<java.time.Instant>any()))
                .thenReturn(java.util.List.of(stale));

        int expired = service.expireStalePayments(java.time.Duration.ofMinutes(30));

        assertThat(expired).isEqualTo(1);
        assertThat(stale.getStatus()).isEqualTo(PaymentTransactionStatus.FAILED);
    }
}
