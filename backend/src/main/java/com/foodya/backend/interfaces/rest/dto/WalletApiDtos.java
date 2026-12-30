package com.foodya.backend.interfaces.rest.dto;

import com.foodya.backend.application.ports.out.WalletPort;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public final class WalletApiDtos {
    private WalletApiDtos() {}
    public record Account(UUID walletId, UUID ownerUserId, String ownerName, String ownerRole,
                          String walletType, BigDecimal balance, String currencyCode, OffsetDateTime updatedAt) {
        public static Account from(WalletPort.Account a) { return new Account(a.id(), a.ownerUserId(), a.ownerName(), a.ownerRole(), a.walletType(), a.balance(), "VND", a.updatedAt()); }
    }
    public record Transaction(UUID transactionId, UUID walletId, String walletType, String transactionType,
                              BigDecimal amount, BigDecimal balanceAfter, UUID orderId, UUID counterpartyId,
                              String description, OffsetDateTime createdAt, UUID paymentTransactionId) {
        public static Transaction from(WalletPort.Transaction t) {
            return new Transaction(t.id(), t.walletId(), t.walletType(), t.transactionType(), t.amount(),
                    t.balanceAfter(), t.orderId(), t.counterpartyId(), t.description(), t.createdAt(),
                    t.paymentTransactionId());
        }
    }
    public record Withdrawal(UUID requestId, UUID walletId, UUID ownerUserId, String ownerName, String ownerRole,
                             String walletType, BigDecimal amount, String bankCode, String bankName,
                             String accountName, String accountNumber, String status, OffsetDateTime requestedAt,
                             OffsetDateTime processedAt, UUID processedBy, String rejectionReason,
                             UUID receiptId, String bankTransactionId, String note, OffsetDateTime transferredAt,
                             UUID transferStartedBy, OffsetDateTime transferStartedAt, boolean sePayPayout) {
        public static Withdrawal from(WalletPort.Withdrawal w) { return new Withdrawal(w.id(),w.walletId(),w.ownerUserId(),w.ownerName(),w.ownerRole(),w.walletType(),w.amount(),w.bankCode(),w.bankName(),w.accountName(),w.accountNumber(),w.status(),w.requestedAt(),w.processedAt(),w.processedBy(),w.rejectionReason(),w.receiptId(),w.bankTransactionId(),w.note(),w.transferredAt(), w.transferStartedBy(), w.transferStartedAt(), w.sePayPayout()); }
    }
    public record RequestWithdrawal(@NotNull @DecimalMin(value="1") BigDecimal amount,
                                    @NotBlank @Size(max=32) String bankCode,
                                    @NotBlank @Size(max=120) String bankName,
                                    @NotBlank @Size(max=160) String accountName,
                                    @NotBlank @Size(max=64) String accountNumber) {}
    public record PayWithdrawal(@NotBlank @Size(max=120) String bankTransactionId,
                                @NotBlank @Size(max=32) String bankCode,
                                @NotBlank @Size(max=64) String accountNumber,
                                @NotBlank @Size(max=160) String accountName,
                                @NotNull @DecimalMin("1") BigDecimal amount,
                                @Size(max=500) String note) {}
    public record RejectWithdrawal(@NotBlank @Size(max=500) String reason, boolean noTransferConfirmed) {}
    public record Transfer(@NotNull @DecimalMin(value="0.01") BigDecimal amount) {}
    public record TopUp(@NotNull @DecimalMin(value="0.01") BigDecimal amount) {}
}
