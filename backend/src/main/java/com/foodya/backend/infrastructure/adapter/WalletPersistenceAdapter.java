package com.foodya.backend.infrastructure.adapter;

import com.foodya.backend.domain.value_objects.TransferEvidence;
import com.foodya.backend.application.exception.ConflictException;
import com.foodya.backend.application.exception.NotFoundException;
import com.foodya.backend.application.ports.out.WalletPort;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
public class WalletPersistenceAdapter implements WalletPort {
    private final JdbcTemplate jdbc;

    public WalletPersistenceAdapter(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static final String WITHDRAWAL_SELECT = """
            SELECT r.*, EXISTS(SELECT 1 FROM sepay_payout_jobs j WHERE j.withdrawal_id=r.id) sepay_payout, COALESCE(p.recipient_name, u.full_name) owner_name, w.wallet_type,
                   p.id receipt_id, p.bank_transaction_id, p.note receipt_note,
                   p.transferred_at receipt_transferred_at
            FROM wallet_withdrawal_requests r
            JOIN users u ON u.id = r.owner_user_id
            JOIN wallet_accounts w ON w.id = r.wallet_id
            LEFT JOIN wallet_transfer_receipts p ON p.withdrawal_request_id = r.id
            """;

    @Override
    public List<Account> listAccounts(String ownerRole, UUID ownerUserId) {
        String sql = """
                SELECT w.id, u.id owner_user_id, u.full_name owner_name, kind.owner_role,
                       kind.wallet_type, COALESCE(w.balance, 0) balance, w.updated_at
                FROM users u
                JOIN (VALUES ('CUSTOMER', 'CUSTOMER', 'CUSTOMER'),
                             ('MERCHANT', 'MERCHANT', 'MERCHANT'),
                             ('DELIVERY', 'DRIVER', 'MAIN'),
                             ('DELIVERY', 'DRIVER', 'ADVANCE'))
                    AS kind(user_role, owner_role, wallet_type) ON kind.user_role = u.role
                LEFT JOIN wallet_accounts w ON w.owner_user_id = u.id AND w.wallet_type = kind.wallet_type
                WHERE u.deleted_at IS NULL
                """;
        List<Object> params = new ArrayList<>();
        if (ownerRole != null) {
            sql += " AND kind.owner_role = ?";
            params.add(ownerRole);
        }
        if (ownerUserId != null) {
            sql += " AND u.id = ?";
            params.add(ownerUserId);
        }
        return jdbc.query(sql + " ORDER BY owner_name, kind.wallet_type", (rs, n) -> account(rs), params.toArray());
    }

    @Override
    public List<Transaction> transactions(UUID ownerUserId, String walletType, int limit) {
        String sql = "SELECT t.*, w.wallet_type FROM wallet_transactions t JOIN wallet_accounts w ON w.id=t.wallet_id WHERE w.owner_user_id=? AND w.wallet_type=? ORDER BY t.created_at DESC LIMIT ?";
        return jdbc.query(sql, (rs, n) -> new Transaction(uuid(rs, "id"), uuid(rs, "wallet_id"), rs.getString("wallet_type"),
                rs.getString("transaction_type"), rs.getBigDecimal("amount"), rs.getBigDecimal("balance_after"),
                uuid(rs, "order_id"), uuid(rs, "counterparty_id"), rs.getString("description"), date(rs, "created_at"),
                uuid(rs, "payment_transaction_id")),
                ownerUserId, walletType, limit);
    }

    @Override
    public List<Withdrawal> listWithdrawals(String status, UUID ownerUserId) {
        String sql = WITHDRAWAL_SELECT + " WHERE 1 = 1";
        List<Object> params = new ArrayList<>();
        if (status != null) {
            sql += " AND r.status = ?";
            params.add(status);
        }
        if (ownerUserId != null) {
            sql += " AND r.owner_user_id = ?";
            params.add(ownerUserId);
        }
        return jdbc.query(sql + " ORDER BY r.requested_at DESC", (rs, n) -> withdrawal(rs), params.toArray());
    }

    @Override
    @Transactional
    public void creditCustomerRefund(UUID customerUserId, UUID orderId, UUID paymentTransactionId,
                                     BigDecimal amount, String actor, String reason) {
        UUID walletId = ensureWallet(customerUserId, "CUSTOMER", "CUSTOMER");
        Account wallet = lockAccount(walletId);
        BigDecimal after = wallet.balance().add(amount);
        // The order lock serializes callbacks and retries. The unique source payment also
        // prevents a second credit if another caller ever bypasses that lock.
        jdbc.update("""
                INSERT INTO wallet_transactions
                    (id, wallet_id, transaction_type, amount, balance_after, order_id, operation_key,
                     description, payment_transaction_id, refund_actor, refund_reason)
                VALUES (?, ?, 'CUSTOMER_REFUND', ?, ?, ?, ?, 'Order refund to Foodya wallet', ?, ?, ?)
                """, UUID.randomUUID(), walletId, amount, after, orderId, "customer-refund:" + paymentTransactionId,
                paymentTransactionId, actor, reason);
        jdbc.update("UPDATE wallet_accounts SET balance=?, updated_at=CURRENT_TIMESTAMP WHERE id=?", after, walletId);
    }

    @Override
    @Transactional
    public Withdrawal requestWithdrawal(UUID ownerUserId, String ownerRole, String walletType, BigDecimal amount,
                                        String bankCode, String bankName, String accountName, String accountNumber,
                                        String idempotencyKey) {
        UUID walletId = ensureWallet(ownerUserId, ownerRole, walletType);
        Account locked = lockAccount(walletId);
        if (idempotencyKey != null) {
            var previous = jdbc.query(WITHDRAWAL_SELECT + " WHERE r.owner_user_id=? AND r.idempotency_key=?",
                    (rs, n) -> withdrawal(rs), ownerUserId, idempotencyKey);
            if (!previous.isEmpty()) {
                Withdrawal existing = previous.getFirst();
                if (!existing.walletId().equals(walletId) || existing.amount().compareTo(amount) != 0
                        || !existing.bankCode().equals(bankCode) || !existing.bankName().equals(bankName)
                        || !existing.accountName().equals(accountName) || !existing.accountNumber().equals(accountNumber)) {
                    throw new ConflictException("Idempotency-Key was used for a different withdrawal");
                }
                return existing;
            }
        }
        if (locked.balance().compareTo(amount) < 0) throw new ConflictException("withdrawal amount exceeds available wallet balance");
        BigDecimal after = locked.balance().subtract(amount);
        jdbc.update("UPDATE wallet_accounts SET balance=?, updated_at=CURRENT_TIMESTAMP WHERE id=?", after, walletId);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO wallet_withdrawal_requests(id,wallet_id,owner_user_id,owner_role,amount,bank_code,bank_name,account_name,account_number,idempotency_key,status) VALUES(?,?,?,?,?,?,?,?,?,?,'PENDING')",
                id, walletId, ownerUserId, ownerRole, amount, bankCode, bankName, accountName, accountNumber, idempotencyKey);
        addTransaction(walletId, "WITHDRAWAL_REQUESTED", amount, after, null, null, "withdrawal:" + id, "Partial withdrawal request created");
        return findWithdrawal(id);
    }

    @Override
    @Transactional
    public Withdrawal payWithdrawal(UUID withdrawalId, String bankTransactionId, String note, TransferEvidence evidence, UUID adminUserId) {
        Withdrawal req = lockWithdrawal(withdrawalId);
        if (req.sePayPayout() && dbProofMissing(withdrawalId, bankTransactionId, adminUserId))
            throw new ConflictException("Wait for both SePay movements to be confirmed");
        if (evidence == null || !evidence.matches(req.bankCode(), req.accountNumber(), req.accountName(), req.amount())) {
            throw new ConflictException("Bank record does not match the withdrawal. Verify the transfer before recording it.");
        }
        if ("PAID".equals(req.status())) {
            if (bankTransactionId.equals(req.bankTransactionId())) return req;
            throw new ConflictException("withdrawal was already recorded with a different bank transaction id");
        }
        if (!"PROCESSING".equals(req.status())) throw new ConflictException("start the external transfer before recording it as paid");
        try {
            jdbc.update("INSERT INTO wallet_transfer_receipts(id,withdrawal_request_id,recipient_user_id,recipient_role,recipient_name,bank_code,bank_name,account_name,account_number,amount,bank_transaction_id,note,recorded_by,transferred_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,CURRENT_TIMESTAMP)",
                    UUID.randomUUID(), req.id(), req.ownerUserId(), req.ownerRole(), req.ownerName(), req.bankCode(), req.bankName(), req.accountName(), req.accountNumber(), req.amount(), bankTransactionId, note, adminUserId);
        } catch (DuplicateKeyException ex) {
            throw new ConflictException("bank transaction id has already been recorded");
        }
        jdbc.update("UPDATE wallet_withdrawal_requests SET status='PAID',processed_at=CURRENT_TIMESTAMP,processed_by=? WHERE id=?", adminUserId, withdrawalId);
        return findWithdrawal(withdrawalId);
    }

    @Override
    @Transactional
    public Withdrawal beginWithdrawalTransfer(UUID withdrawalId, UUID adminUserId) {
        Withdrawal req = lockWithdrawal(withdrawalId);
        if (!"PENDING".equals(req.status())) throw new ConflictException("only pending withdrawals can enter processing");
        jdbc.update("UPDATE wallet_withdrawal_requests SET status='PROCESSING',transfer_started_at=CURRENT_TIMESTAMP,transfer_started_by=? WHERE id=?", adminUserId, withdrawalId);
        return findWithdrawal(withdrawalId);
    }

    @Override
    @Transactional
    public Withdrawal rejectWithdrawal(UUID withdrawalId, String reason, boolean noTransferConfirmed, UUID adminUserId) {
        Withdrawal req = lockWithdrawal(withdrawalId);
        if (req.sePayPayout()) throw new ConflictException("Reconcile both SePay movements before releasing funds");
        if (!"PENDING".equals(req.status()) && !"PROCESSING".equals(req.status())) throw new ConflictException("only pending or processing withdrawals can be rejected");
        if ("PROCESSING".equals(req.status()) && !noTransferConfirmed) {
            throw new ConflictException("Verify that no money was sent before releasing the reserved balance");
        }
        Account wallet = lockAccount(req.walletId());
        BigDecimal after = wallet.balance().add(req.amount());
        jdbc.update("UPDATE wallet_accounts SET balance=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", after, req.walletId());
        addTransaction(req.walletId(), "WITHDRAWAL_REJECTED", req.amount(), after, null, null, "withdrawal-rejected:" + req.id(), "Rejected withdrawal returned to available balance");
        jdbc.update("UPDATE wallet_withdrawal_requests SET status='REJECTED',processed_at=CURRENT_TIMESTAMP,processed_by=?,rejection_reason=? WHERE id=?", adminUserId, reason, withdrawalId);
        return findWithdrawal(withdrawalId);
    }

    @Override
    @Transactional
    public Withdrawal cancelWithdrawal(UUID withdrawalId, UUID ownerUserId) {
        Withdrawal req = lockWithdrawal(withdrawalId);
        if (!req.ownerUserId().equals(ownerUserId)) throw new NotFoundException("withdrawal request not found");
        if (!"PENDING".equals(req.status())) throw new ConflictException("only pending withdrawals can be cancelled");
        Account wallet = lockAccount(req.walletId());
        BigDecimal after = wallet.balance().add(req.amount());
        jdbc.update("UPDATE wallet_accounts SET balance=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", after, req.walletId());
        addTransaction(req.walletId(), "WITHDRAWAL_CANCELLED", req.amount(), after, null, null,
                "withdrawal-cancelled:" + req.id(), "Pending withdrawal cancelled; reserved funds returned");
        jdbc.update("UPDATE wallet_withdrawal_requests SET status='CANCELLED',processed_at=CURRENT_TIMESTAMP,processed_by=? WHERE id=?", ownerUserId, withdrawalId);
        return findWithdrawal(withdrawalId);
    }

    @Override
    @Transactional
    public void transferAdvanceToMain(UUID driverUserId, BigDecimal amount) {
        UUID advanceId = ensureWallet(driverUserId, "DRIVER", "ADVANCE");
        UUID mainId = ensureWallet(driverUserId, "DRIVER", "MAIN");
        Account[] locked = lockPair(advanceId, mainId);
        Account advance = locked[0].id().equals(advanceId) ? locked[0] : locked[1];
        Account main = locked[0].id().equals(mainId) ? locked[0] : locked[1];
        if (advance.balance().compareTo(amount) < 0) throw new ConflictException("transfer exceeds available advance wallet balance");
        BigDecimal advanceAfter = advance.balance().subtract(amount);
        BigDecimal mainAfter = main.balance().add(amount);
        jdbc.update("UPDATE wallet_accounts SET balance=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", advanceAfter, advanceId);
        jdbc.update("UPDATE wallet_accounts SET balance=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", mainAfter, mainId);
        UUID transferId = UUID.randomUUID();
        addTransaction(advanceId, "ADVANCE_TO_MAIN", amount, advanceAfter, null, driverUserId, "wallet-transfer:" + transferId + ":debit", "Moved to main wallet");
        addTransaction(mainId, "ADVANCE_TO_MAIN", amount, mainAfter, null, driverUserId, "wallet-transfer:" + transferId + ":credit", "Received from advance wallet");
    }

    @Override
    @Transactional
    public void transferMainToAdvance(UUID driverUserId, BigDecimal amount) {
        UUID advanceId = ensureWallet(driverUserId, "DRIVER", "ADVANCE");
        UUID mainId = ensureWallet(driverUserId, "DRIVER", "MAIN");
        Account[] locked = lockPair(advanceId, mainId);
        Account advance = locked[0].id().equals(advanceId) ? locked[0] : locked[1];
        Account main = locked[0].id().equals(mainId) ? locked[0] : locked[1];
        if (main.balance().compareTo(amount) < 0) throw new ConflictException("transfer exceeds available main wallet balance");
        BigDecimal mainAfter = main.balance().subtract(amount);
        BigDecimal advanceAfter = advance.balance().add(amount);
        jdbc.update("UPDATE wallet_accounts SET balance=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", mainAfter, mainId);
        jdbc.update("UPDATE wallet_accounts SET balance=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", advanceAfter, advanceId);
        UUID transferId = UUID.randomUUID();
        addTransaction(mainId, "MAIN_TO_ADVANCE", amount, mainAfter, null, driverUserId, "wallet-transfer:" + transferId + ":debit", "Moved to advance wallet");
        addTransaction(advanceId, "MAIN_TO_ADVANCE", amount, advanceAfter, null, driverUserId, "wallet-transfer:" + transferId + ":credit", "Received from main wallet");
    }

    @Override
    @Transactional
    public void fundCodPickup(UUID orderId, UUID driverUserId, UUID merchantUserId, BigDecimal advanceDebit,
                              BigDecimal merchantCredit, BigDecimal platformFee) {
        if (jdbc.queryForObject("SELECT COUNT(*) FROM cod_wallet_advances WHERE order_id=?", Integer.class, orderId) > 0) return;
        UUID advanceId = ensureWallet(driverUserId, "DRIVER", "ADVANCE");
        UUID merchantId = ensureWallet(merchantUserId, "MERCHANT", "MERCHANT");
        Account advance = lockAccount(advanceId);
        Account merchant = lockAccount(merchantId);
        if (advance.balance().compareTo(advanceDebit) < 0) throw new ConflictException("driver advance wallet has insufficient balance for COD order pickup");
        BigDecimal advanceAfter = advance.balance().subtract(advanceDebit);
        BigDecimal merchantAfter = merchant.balance().add(merchantCredit);
        jdbc.update("UPDATE wallet_accounts SET balance=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", advanceAfter, advanceId);
        jdbc.update("UPDATE wallet_accounts SET balance=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", merchantAfter, merchantId);
        jdbc.update("INSERT INTO cod_wallet_advances(order_id,driver_user_id,merchant_user_id,advance_wallet_debit,merchant_wallet_credit,platform_fee_amount,status,picked_up_at) VALUES(?,?,?,?,?,?,'ACTIVE',CURRENT_TIMESTAMP)",
                orderId, driverUserId, merchantUserId, advanceDebit, merchantCredit, platformFee);
        addTransaction(advanceId, "COD_ADVANCE", advanceDebit, advanceAfter, orderId, merchantUserId, "cod-pickup:" + orderId + ":driver", "COD prefunding: merchant share plus platform fee");
        addTransaction(merchantId, "COD_MERCHANT_CREDIT", merchantCredit, merchantAfter, orderId, driverUserId, "cod-pickup:" + orderId + ":merchant", "Merchant proceeds credited when driver picked up COD order");
    }

    @Override
    @Transactional
    public void creditOnlineMerchantAtPickup(UUID orderId, UUID driverUserId, UUID merchantUserId, BigDecimal merchantCredit) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM wallet_order_credits WHERE order_id=?", Integer.class, orderId);
        if (count != null && count > 0) return;
        UUID walletId = ensureWallet(merchantUserId, "MERCHANT", "MERCHANT");
        Account wallet = lockAccount(walletId);
        BigDecimal after = wallet.balance().add(merchantCredit);
        jdbc.update("INSERT INTO wallet_order_credits(order_id,driver_user_id,merchant_user_id,merchant_credit_amount) VALUES(?,?,?,?)",
                orderId, driverUserId, merchantUserId, merchantCredit);
        jdbc.update("UPDATE wallet_accounts SET balance=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", after, walletId);
        if (merchantCredit.signum() > 0) addTransaction(walletId, "ONLINE_MERCHANT_CREDIT", merchantCredit, after, orderId, driverUserId,
                "online-pickup:" + orderId + ":merchant", "Merchant proceeds credited at driver pickup for paid online order");
    }

    @Override
    @Transactional
    public void creditOnlineDriverEarning(UUID orderId, UUID driverUserId, BigDecimal driverEarning) {
        List<Boolean> paid = jdbc.query("SELECT driver_earning_paid FROM wallet_order_credits WHERE order_id=? AND driver_user_id=? FOR UPDATE",
                (rs,n) -> rs.getBoolean(1), orderId, driverUserId);
        if (paid.isEmpty()) throw new ConflictException("merchant pickup credit is missing for this online order");
        if (paid.get(0)) return;
        UUID walletId = ensureWallet(driverUserId, "DRIVER", "MAIN");
        Account wallet = lockAccount(walletId);
        BigDecimal after = wallet.balance().add(driverEarning);
        jdbc.update("UPDATE wallet_accounts SET balance=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", after, walletId);
        if (driverEarning.signum() > 0) addTransaction(walletId, "DELIVERY_EARNING", driverEarning, after, orderId, null,
                "online-delivery:" + orderId + ":driver", "Delivery earnings credited after successful paid online order");
        jdbc.update("UPDATE wallet_order_credits SET driver_earning_amount=?,driver_earning_paid=TRUE,driver_paid_at=CURRENT_TIMESTAMP WHERE order_id=?",
                driverEarning, orderId);
    }

    @Override
    @Transactional
    public void refundCodAdvanceOnFailure(UUID orderId, UUID driverUserId) {
        List<BigDecimal> amounts = jdbc.query("SELECT advance_wallet_debit FROM cod_wallet_advances WHERE order_id=? AND driver_user_id=? AND status='ACTIVE' FOR UPDATE",
                (rs, n) -> rs.getBigDecimal(1), orderId, driverUserId);
        if (amounts.isEmpty()) return;
        BigDecimal amount = amounts.get(0);
        UUID walletId = ensureWallet(driverUserId, "DRIVER", "ADVANCE");
        Account wallet = lockAccount(walletId);
        BigDecimal after = wallet.balance().add(amount);
        jdbc.update("UPDATE wallet_accounts SET balance=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", after, walletId);
        addTransaction(walletId, "COD_ADVANCE_REFUND", amount, after, orderId, null, "cod-failure-refund:" + orderId, "Platform-funded refund of COD advance after failed delivery");
        jdbc.update("UPDATE cod_wallet_advances SET status='REFUNDED',refunded_at=CURRENT_TIMESTAMP WHERE order_id=?", orderId);
    }

    @Override
    @Transactional
    public TopUp createAdvanceTopUp(UUID driverUserId, UUID topUpId, BigDecimal amount, String transactionRef) {
        UUID walletId = ensureWallet(driverUserId, "DRIVER", "ADVANCE");
        jdbc.update("INSERT INTO wallet_top_ups(id,wallet_id,amount,gateway_transaction_ref,status) VALUES(?,?,?,?,'PENDING')",
                topUpId, walletId, amount, transactionRef);
        return new TopUp(topUpId, walletId, amount, transactionRef);
    }

    @Override
    @Transactional
    public boolean completeTopUp(String transactionRef, BigDecimal amount, String gatewayTransactionNo) {
        List<TopUp> rows = jdbc.query("SELECT id,wallet_id,amount,gateway_transaction_ref FROM wallet_top_ups WHERE gateway_transaction_ref=? FOR UPDATE",
                (rs,n) -> new TopUp(uuid(rs,"id"),uuid(rs,"wallet_id"),rs.getBigDecimal("amount"),rs.getString("gateway_transaction_ref")), transactionRef);
        if (rows.isEmpty()) return false;
        TopUp topUp = rows.get(0);
        String status = jdbc.queryForObject("SELECT status FROM wallet_top_ups WHERE id=?", String.class, topUp.id());
        if (topUp.amount().compareTo(amount) != 0) return false;
        if (!"PENDING".equals(status)) return false;
        Account wallet = lockAccount(topUp.walletId());
        BigDecimal after = wallet.balance().add(topUp.amount());
        jdbc.update("UPDATE wallet_accounts SET balance=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", after, topUp.walletId());
        addTransaction(topUp.walletId(), "SEPAY_TOPUP", topUp.amount(), after, null, null,
                "sepay-topup:" + topUp.id(), "Wallet advance top-up " + gatewayTransactionNo);
        jdbc.update("UPDATE wallet_top_ups SET status='COMPLETED',gateway_transaction_no=?,completed_at=CURRENT_TIMESTAMP WHERE id=?", gatewayTransactionNo, topUp.id());
        return true;
    }

    private UUID ensureWallet(UUID ownerId, String ownerRole, String walletType) {
        String lookup = "SELECT id FROM wallet_accounts WHERE owner_user_id=? AND wallet_type=?";
        List<UUID> ids = jdbc.queryForList(lookup, UUID.class, ownerId, walletType);
        if (!ids.isEmpty()) return ids.getFirst();
        // Serialize first use of a wallet. Catching a uniqueness error inside a PostgreSQL
        // transaction would leave the transaction aborted.
        jdbc.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE", UUID.class, ownerId);
        ids = jdbc.queryForList(lookup, UUID.class, ownerId, walletType);
        if (!ids.isEmpty()) return ids.getFirst();
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO wallet_accounts(id,owner_user_id,owner_role,wallet_type,balance) VALUES(?,?,?,?,0)",
                id, ownerId, ownerRole, walletType);
        return id;
    }
    private Account lockAccount(UUID id) {
        return jdbc.queryForObject("SELECT w.id,w.owner_user_id,u.full_name owner_name,w.owner_role,w.wallet_type,w.balance,w.updated_at FROM wallet_accounts w JOIN users u ON u.id=w.owner_user_id WHERE w.id=? FOR UPDATE", (rs, n) -> account(rs), id);
    }
    private Account[] lockPair(UUID firstId, UUID secondId) {
        UUID low = firstId.toString().compareTo(secondId.toString()) <= 0 ? firstId : secondId;
        UUID high = low.equals(firstId) ? secondId : firstId;
        return new Account[]{lockAccount(low), lockAccount(high)};
    }
    private boolean dbProofMissing(UUID id, String transaction, UUID admin) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM sepay_payout_jobs WHERE withdrawal_id=? AND debit_id IS NOT NULL
                AND credit_id IS NOT NULL AND CONCAT('SEPAY-', CAST(credit_id AS VARCHAR))=? AND actor=?
                """,Integer.class,id,transaction,admin) != 1;
    }

    private Withdrawal lockWithdrawal(UUID id) {
        if (jdbc.queryForList("SELECT id FROM wallet_withdrawal_requests WHERE id=? FOR UPDATE", UUID.class, id).isEmpty())
            throw new NotFoundException("withdrawal request not found");
        return findWithdrawal(id);
    }
    @Override
    public Withdrawal findWithdrawal(UUID id) {
        return jdbc.query(WITHDRAWAL_SELECT + " WHERE r.id=?", (rs, n) -> withdrawal(rs), id).stream()
                .findFirst().orElseThrow(() -> new NotFoundException("withdrawal request not found"));
    }
    private void addTransaction(UUID walletId, String type, BigDecimal amount, BigDecimal balanceAfter,
                                UUID orderId, UUID counterpartyId, String operationKey, String description) {
        jdbc.update("INSERT INTO wallet_transactions(id,wallet_id,transaction_type,amount,balance_after,order_id,counterparty_id,operation_key,description) VALUES(?,?,?,?,?,?,?,?,?)",
                UUID.randomUUID(), walletId, type, amount, balanceAfter, orderId, counterpartyId, operationKey, description);
    }
    private static Account account(ResultSet rs) throws SQLException {
        return new Account(uuid(rs,"id"), uuid(rs,"owner_user_id"), rs.getString("owner_name"), rs.getString("owner_role"), rs.getString("wallet_type"), rs.getBigDecimal("balance"), date(rs,"updated_at"));
    }
    private static Withdrawal withdrawal(ResultSet rs) throws SQLException {
        return new Withdrawal(uuid(rs,"id"), uuid(rs,"wallet_id"), uuid(rs,"owner_user_id"), rs.getString("owner_name"), rs.getString("owner_role"), rs.getString("wallet_type"), rs.getBigDecimal("amount"), rs.getString("bank_code"), rs.getString("bank_name"), rs.getString("account_name"), rs.getString("account_number"), rs.getString("status"), date(rs,"requested_at"), date(rs,"processed_at"), uuid(rs,"processed_by"), rs.getString("rejection_reason"), uuid(rs,"receipt_id"), rs.getString("bank_transaction_id"), rs.getString("receipt_note"), date(rs,"receipt_transferred_at"),
                uuid(rs, "transfer_started_by"), date(rs, "transfer_started_at"), rs.getBoolean("sepay_payout"));
    }
    private static UUID uuid(ResultSet rs, String col) throws SQLException { return rs.getObject(col, UUID.class); }
    private static OffsetDateTime date(ResultSet rs, String col) throws SQLException { var ts = rs.getTimestamp(col); return ts == null ? null : ts.toInstant().atOffset(ZoneOffset.UTC); }
}
