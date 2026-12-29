package com.foodya.backend.application.ports.out;

import com.foodya.backend.domain.value_objects.TransferEvidence;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Persistence boundary for internal wallet balances and their immutable activity history. */
public interface WalletPort {
    record Account(UUID id, UUID ownerUserId, String ownerName, String ownerRole, String walletType,
                   BigDecimal balance, OffsetDateTime updatedAt) {}
    record Transaction(UUID id, UUID walletId, String walletType, String transactionType, BigDecimal amount,
                       BigDecimal balanceAfter, UUID orderId, UUID counterpartyId, String description,
                       OffsetDateTime createdAt, UUID paymentTransactionId) {}
    record Withdrawal(UUID id, UUID walletId, UUID ownerUserId, String ownerName, String ownerRole,
                      String walletType, BigDecimal amount, String bankCode, String bankName,
                      String accountName, String accountNumber, String status, OffsetDateTime requestedAt,
                      OffsetDateTime processedAt, UUID processedBy, String rejectionReason,
                      UUID receiptId, String bankTransactionId, String note, OffsetDateTime transferredAt,
                      UUID transferStartedBy, OffsetDateTime transferStartedAt) {}
    record TopUp(UUID id, UUID walletId, BigDecimal amount, String transactionRef) {}

    List<Account> listAccounts(String ownerRole, UUID ownerUserId);
    List<Transaction> transactions(UUID ownerUserId, String walletType, int limit);
    List<Withdrawal> listWithdrawals(String status, UUID ownerUserId);
    void creditCustomerRefund(UUID customerUserId, UUID orderId, UUID paymentTransactionId,
                              BigDecimal amount, String actor, String reason);
    Withdrawal requestWithdrawal(UUID ownerUserId, String ownerRole, String walletType, BigDecimal amount,
                                 String bankCode, String bankName, String accountName, String accountNumber,
                                 String idempotencyKey);
    Withdrawal beginWithdrawalTransfer(UUID withdrawalId, UUID adminUserId);
    Withdrawal payWithdrawal(UUID withdrawalId, String bankTransactionId, String note, TransferEvidence evidence, UUID adminUserId);
    Withdrawal rejectWithdrawal(UUID withdrawalId, String reason, boolean noTransferConfirmed, UUID adminUserId);
    Withdrawal cancelWithdrawal(UUID withdrawalId, UUID ownerUserId);
    void transferAdvanceToMain(UUID driverUserId, BigDecimal amount);
    void transferMainToAdvance(UUID driverUserId, BigDecimal amount);
    void fundCodPickup(UUID orderId, UUID driverUserId, UUID merchantUserId, BigDecimal advanceDebit,
                       BigDecimal merchantCredit, BigDecimal platformFee);
    void creditOnlineMerchantAtPickup(UUID orderId, UUID driverUserId, UUID merchantUserId, BigDecimal merchantCredit);
    void creditOnlineDriverEarning(UUID orderId, UUID driverUserId, BigDecimal driverEarning);
    void refundCodAdvanceOnFailure(UUID orderId, UUID driverUserId);
    TopUp createAdvanceTopUp(UUID driverUserId, UUID topUpId, BigDecimal amount, String transactionRef);
    boolean hasTopUp(String transactionRef);
    boolean completeTopUp(String transactionRef, BigDecimal amount, String gatewayTransactionNo);
    boolean failTopUp(String transactionRef);
}
