package com.foodya.backend.application.usecases;

import com.foodya.backend.domain.value_objects.TransferEvidence;
import com.foodya.backend.application.exception.ForbiddenException;
import com.foodya.backend.application.exception.NotFoundException;
import com.foodya.backend.application.exception.ValidationException;
import com.foodya.backend.application.dto.WalletTopUpView;
import com.foodya.backend.application.dto.PaymentGatewayDtos.PaymentInitRequest;
import com.foodya.backend.application.ports.in.WalletUseCase;
import com.foodya.backend.application.ports.out.PaymentGatewayPort;
import com.foodya.backend.application.ports.out.OrderManagementPort;
import com.foodya.backend.application.ports.out.RestaurantPort;
import com.foodya.backend.application.ports.out.UserAccountPort;
import com.foodya.backend.application.ports.out.WalletPort;
import com.foodya.backend.domain.entities.Order;
import com.foodya.backend.domain.value_objects.OrderStatus;
import com.foodya.backend.domain.value_objects.PaymentMethod;
import com.foodya.backend.domain.value_objects.PaymentStatus;
import com.foodya.backend.domain.value_objects.UserRole;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Wallet rules: merchant proceeds are subtotal minus commission; driver COD float is total minus cash earnings. */
public class WalletService implements WalletUseCase {
    private final WalletPort walletPort;
    private final UserAccountPort userAccountPort;
    private final OrderManagementPort orderManagementPort;
    private final RestaurantPort restaurantPort;
    private final PaymentGatewayPort paymentGatewayPort;

    public WalletService(WalletPort walletPort, UserAccountPort userAccountPort,
                         OrderManagementPort orderManagementPort, RestaurantPort restaurantPort,
                         PaymentGatewayPort paymentGatewayPort) {
        this.walletPort = walletPort;
        this.userAccountPort = userAccountPort;
        this.orderManagementPort = orderManagementPort;
        this.restaurantPort = restaurantPort;
        this.paymentGatewayPort = paymentGatewayPort;
    }

    @Override public List<WalletPort.Account> accounts(String ownerRole) {
        String role = ownerRole == null || ownerRole.isBlank() ? null : role(ownerRole);
        return walletPort.listAccounts(role, null);
    }
    @Override public List<WalletPort.Account> ownAccounts(UUID ownerUserId) {
        return walletPort.listAccounts(null, java.util.Objects.requireNonNull(ownerUserId));
    }
    @Override public List<WalletPort.Transaction> transactions(UUID ownerUserId, String walletType, int limit) {
        if (limit < 1 || limit > 200) throw invalid("limit", "must be between 1 and 200");
        return walletPort.transactions(ownerUserId, type(walletType), limit);
    }
    @Override public List<WalletPort.Withdrawal> withdrawals(String status) {
        if (status == null || status.isBlank()) return walletPort.listWithdrawals(null, null);
        String normalized = status.trim().toUpperCase();
        if (!List.of("PENDING", "PROCESSING", "PAID", "REJECTED", "CANCELLED").contains(normalized)) throw invalid("status", "must be PENDING, PROCESSING, PAID, REJECTED or CANCELLED");
        return walletPort.listWithdrawals(normalized, null);
    }
    @Override public List<WalletPort.Withdrawal> ownWithdrawals(UUID ownerUserId) {
        return walletPort.listWithdrawals(null, java.util.Objects.requireNonNull(ownerUserId));
    }
    @Override public WalletPort.Withdrawal requestWithdrawal(UUID ownerUserId, BigDecimal amount,
                                                              String bankCode, String bankName, String accountName,
                                                              String accountNumber, String idempotencyKey) {
        var account = userAccountPort.findById(ownerUserId).orElseThrow(() -> new NotFoundException("user not found"));
        String selectedType = switch (account.getRole()) {
            case CUSTOMER -> "CUSTOMER";
            case MERCHANT -> "MERCHANT";
            case DELIVERY -> "MAIN";
            case ADMIN -> throw new ForbiddenException("role cannot withdraw from a wallet");
        };
        if (idempotencyKey != null && (idempotencyKey.isBlank() || idempotencyKey.length() > 80))
            throw invalid("Idempotency-Key", "must contain 1 to 80 characters");
        validateAmount(amount);
        if (blank(bankCode) || blank(bankName) || blank(accountName) || blank(accountNumber))
            throw invalid("bankAccount", "bank code, bank name, account name and account number are required");
        return walletPort.requestWithdrawal(ownerUserId, role(account.getRole().name()), selectedType, amount,
                bankCode.trim(), bankName.trim(), accountName.trim(), accountNumber.trim(),
                idempotencyKey == null ? null : idempotencyKey.trim());
    }
    @Override public WalletPort.Withdrawal payWithdrawal(UUID id, String bankTransactionId, String note, TransferEvidence evidence, UUID adminUserId) {
        if (blank(bankTransactionId)) throw invalid("bankTransactionId", "is required after the external transfer succeeds");
        if (evidence == null) throw invalid("bankRecord", "bank transfer details are required");
        validateAmount(evidence.amount());
        return walletPort.payWithdrawal(id, bankTransactionId.trim(), note == null ? null : note.trim(), evidence, adminUserId);
    }
    @Override public WalletPort.Withdrawal beginWithdrawalTransfer(UUID id, UUID adminUserId) {
        return walletPort.beginWithdrawalTransfer(id, adminUserId);
    }
    @Override public WalletPort.Withdrawal rejectWithdrawal(UUID id, String reason, boolean noTransferConfirmed, UUID adminUserId) {
        if (blank(reason)) throw invalid("reason", "is required when rejecting a request");
        return walletPort.rejectWithdrawal(id, reason.trim(), noTransferConfirmed, adminUserId);
    }
    @Override public WalletPort.Withdrawal cancelWithdrawal(UUID id, UUID ownerUserId) {
        var account = userAccountPort.findById(ownerUserId).orElseThrow(() -> new NotFoundException("user not found"));
        if (account.getRole() == UserRole.ADMIN)
            throw new ForbiddenException("role cannot cancel wallet withdrawal requests");
        return walletPort.cancelWithdrawal(id, ownerUserId);
    }
    @Override public void transferAdvanceToMain(UUID driverUserId, BigDecimal amount) {
        validateAmount(amount);
        requireRole(driverUserId, UserRole.DELIVERY);
        walletPort.transferAdvanceToMain(driverUserId, amount);
    }
    @Override public void transferMainToAdvance(UUID driverUserId, BigDecimal amount) {
        validateAmount(amount);
        requireRole(driverUserId, UserRole.DELIVERY);
        walletPort.transferMainToAdvance(driverUserId, amount);
    }
    @Override public void fundCodPickup(UUID orderId, UUID driverUserId) {
        Order order = orderManagementPort.findById(orderId).orElseThrow(() -> new NotFoundException("order not found"));
        if (driverUserId == null || !driverUserId.equals(order.getDriverUserId())) throw new ForbiddenException("order is assigned to another driver");
        if (order.getStatus() != OrderStatus.ASSIGNED && order.getStatus() != OrderStatus.PREPARING
                && order.getStatus() != OrderStatus.DELIVERING)
            throw invalid("status", "wallet pickup accounting is only allowed for an assigned or picked-up order");
        var restaurant = restaurantPort.findById(order.getRestaurantId()).orElseThrow(() -> new NotFoundException("restaurant not found"));
        BigDecimal subtotal = money(order.getSubtotalAmount());
        BigDecimal commission = money(order.getCommissionAmount());
        BigDecimal margin = money(order.getShippingFeeMarginAmount());
        BigDecimal merchantCredit = subtotal.subtract(commission).max(BigDecimal.ZERO);
        if (order.getPaymentMethod() != PaymentMethod.COD) {
            if (order.getPaymentStatus() != PaymentStatus.PAID) throw invalid("paymentStatus", "online orders must be paid before pickup");
            walletPort.creditOnlineMerchantAtPickup(orderId, driverUserId, restaurant.getOwnerUserId(), merchantCredit);
            return;
        }
        BigDecimal driverCashEarning = money(order.getDeliveryFee()).subtract(margin).max(BigDecimal.ZERO);
        BigDecimal advanceDebit = money(order.getTotalAmount()).subtract(driverCashEarning);
        BigDecimal platformFee = commission.add(margin);
        if (advanceDebit.signum() < 0 || merchantCredit.add(platformFee).compareTo(advanceDebit) != 0)
            throw new ValidationException("order financial breakdown is inconsistent", Map.of("orderId", "subtotal, total, commission and shipping margin do not balance"));
        walletPort.fundCodPickup(orderId, driverUserId, restaurant.getOwnerUserId(), advanceDebit, merchantCredit, platformFee);
    }
    @Override public void creditDriverEarningOnDelivery(UUID orderId, UUID driverUserId) {
        Order order = orderManagementPort.findById(orderId).orElseThrow(() -> new NotFoundException("order not found"));
        if (driverUserId == null || !driverUserId.equals(order.getDriverUserId())) throw new ForbiddenException("order is assigned to another driver");
        if (order.getPaymentMethod() == PaymentMethod.COD) return; // COD driver retains the delivery cash.
        if (order.getStatus() != OrderStatus.SUCCESS || order.getPaymentStatus() != PaymentStatus.PAID)
            throw invalid("order", "online driver earnings can be credited only after a paid order is delivered");
        BigDecimal earning = money(order.getDeliveryFee()).subtract(money(order.getShippingFeeMarginAmount())).max(BigDecimal.ZERO);
        walletPort.creditOnlineDriverEarning(orderId, driverUserId, earning);
    }
    @Override public void refundCodAdvanceOnFailure(UUID orderId, UUID driverUserId) {
        walletPort.refundCodAdvanceOnFailure(orderId, driverUserId);
    }
    @Override public WalletTopUpView createAdvanceTopUp(UUID driverUserId, BigDecimal amount, String ipAddress) {
        validateAmount(amount);
        requireRole(driverUserId, UserRole.DELIVERY);
        UUID topUpId = UUID.randomUUID();
        String orderCode = "WALLET" + topUpId.toString().replace("-", "").substring(0, 20).toUpperCase();
        var initiated = paymentGatewayPort.initiate(new PaymentInitRequest(topUpId, orderCode, amount,
                "Nap tien vi ung Foodya " + orderCode, null, ipAddress, "VNPAY"));
        walletPort.createAdvanceTopUp(driverUserId, topUpId, amount, initiated.transactionRef());
        return new WalletTopUpView(topUpId, initiated.paymentUrl(), initiated.transactionRef(), amount);
    }
    private void requireRole(UUID id, UserRole expected) {
        var user = userAccountPort.findById(id).orElseThrow(() -> new NotFoundException("user not found"));
        if (user.getRole() != expected) throw new ForbiddenException("user role cannot perform this wallet action");
    }
    private static String role(String raw) {
        String v = raw.trim().toUpperCase();
        if (v.equals("DELIVERY")) return "DRIVER";
        if (List.of("CUSTOMER", "MERCHANT", "DRIVER").contains(v)) return v;
        throw invalid("ownerRole", "must be CUSTOMER, MERCHANT or DRIVER");
    }
    private static String type(String raw) {
        String v = raw == null ? "" : raw.trim().toUpperCase();
        if (List.of("CUSTOMER", "MERCHANT", "MAIN", "ADVANCE").contains(v)) return v;
        throw invalid("walletType", "must be CUSTOMER, MERCHANT, MAIN or ADVANCE");
    }
    private static void validateAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0 || amount.stripTrailingZeros().scale() > 0) throw invalid("amount", "must be a positive whole VND amount");
    }
    private static BigDecimal money(BigDecimal value) { return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP); }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static ValidationException invalid(String field, String message) { return new ValidationException("invalid wallet request", Map.of(field, message)); }
}
