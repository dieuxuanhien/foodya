package com.foodya.backend.application.ports.in;

import com.foodya.backend.domain.value_objects.TransferEvidence;
import com.foodya.backend.application.dto.WalletTopUpView;
import com.foodya.backend.application.ports.out.WalletPort;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public interface WalletUseCase {
    List<WalletPort.Account> accounts(String ownerRole);
    List<WalletPort.Account> ownAccounts(UUID ownerUserId);
    List<WalletPort.Transaction> transactions(UUID ownerUserId, String walletType, int limit);
    List<WalletPort.Withdrawal> withdrawals(String status);
    List<WalletPort.Withdrawal> ownWithdrawals(UUID ownerUserId);
    WalletPort.Withdrawal requestWithdrawal(UUID ownerUserId, BigDecimal amount,
                                            String bankCode, String bankName, String accountName, String accountNumber,
                                            String idempotencyKey);
    WalletPort.Withdrawal beginWithdrawalTransfer(UUID id, UUID adminUserId);
    WalletPort.Withdrawal payWithdrawal(UUID id, String bankTransactionId, String note, TransferEvidence evidence, UUID adminUserId);
    WalletPort.Withdrawal rejectWithdrawal(UUID id, String reason, boolean noTransferConfirmed, UUID adminUserId);
    WalletPort.Withdrawal cancelWithdrawal(UUID id, UUID ownerUserId);
    void transferAdvanceToMain(UUID driverUserId, BigDecimal amount);
    void transferMainToAdvance(UUID driverUserId, BigDecimal amount);
    void fundCodPickup(UUID orderId, UUID driverUserId);
    void creditDriverEarningOnDelivery(UUID orderId, UUID driverUserId);
    void refundCodAdvanceOnFailure(UUID orderId, UUID driverUserId);
    WalletTopUpView createAdvanceTopUp(UUID driverUserId, BigDecimal amount, String ipAddress);
}
