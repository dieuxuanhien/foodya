package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/** Demo-only history for the original V10/V12 accounts. No bank or payment gateway is called. */
public class V49__seed_demo_wallets extends BaseJavaMigration {
    private static final UUID ADMIN = UUID.fromString("12121212-1212-1212-1212-121212121212");
    private static final UUID MERCHANT = UUID.fromString("13131313-1313-1313-1313-131313131313");
    private static final UUID DRIVER = UUID.fromString("14141414-1414-1414-1414-141414141414");
    private static final UUID CUSTOMER = UUID.fromString("15151515-1515-1515-1515-151515151515");
    private static final UUID SECOND_DRIVER = UUID.fromString("55555555-5555-5555-5555-555555555555");
    private static final UUID NOODLES = UUID.fromString("18181818-1818-1818-1818-181818181818");
    private static final UUID SOUP = UUID.fromString("19191919-1919-1919-1919-191919191919");
    private static final int FEE = 15_000;

    @Override
    public void migrate(Context context) {
        if ("false".equalsIgnoreCase(context.getConfiguration().getPlaceholders().get("walletdemo"))) return;
        var source = new SingleConnectionDataSource(context.getConnection(), true);
        var db = new JdbcTemplate(source);
        // Never mix simulated money into a wallet already used by an application user.
        int eligible = db.queryForObject("""
                SELECT COUNT(*) FROM users u
                WHERE deleted_at IS NULL AND status = 'ACTIVE' AND (
                    (id = ? AND username = 'api_admin' AND role = 'ADMIN') OR
                    (id = ? AND username = 'api_merchant' AND role = 'MERCHANT') OR
                    (id = ? AND username = 'api_delivery' AND role = 'DELIVERY') OR
                    (id = ? AND username = 'api_customer' AND role = 'CUSTOMER') OR
                    (id = ? AND username = 'delivery_user' AND role = 'DELIVERY')
                ) AND NOT EXISTS (SELECT 1 FROM wallet_accounts w WHERE w.owner_user_id = u.id)
                """, Integer.class, ADMIN, MERCHANT, DRIVER, CUSTOMER, SECOND_DRIVER);
        if (eligible != 5) return;
        new Demo(db).seed();
    }

    private record Wallet(UUID id, UUID owner, String role, String name, String number) {}

    private static final class Demo {
        private final JdbcTemplate db;
        private final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC).withNano(0);
        private final Wallet merchant;
        private final Wallet main;
        private final Wallet advance;
        private final Wallet customer;

        Demo(JdbcTemplate db) {
            this.db = db;
            merchant = wallet(MERCHANT, "MERCHANT", "MERCHANT", "DEMO-000001");
            main = wallet(DRIVER, "DRIVER", "MAIN", "DEMO-000002");
            advance = wallet(DRIVER, "DRIVER", "ADVANCE", null);
            customer = wallet(CUSTOMER, "CUSTOMER", "CUSTOMER", "DEMO-000003");
        }

        void seed() {
            Wallet low = wallet(SECOND_DRIVER, "DRIVER", "ADVANCE", null);
            wallet(SECOND_DRIVER, "DRIVER", "MAIN", "DEMO-000004");
            topUp(low, 50_000, "DEMO49-TOPUP-LOW");
            topUp(advance, 500_000, "DEMO49-TOPUP");
            order("DEMO49-ONLINE", NOODLES, true, false, 240);
            order("DEMO49-COD", NOODLES, false, false, 190);
            order("DEMO49-COD-FAILED", SOUP, false, true, 140);
            order("DEMO49-REFUND", SOUP, true, true, 90);

            transfer(advance, main, "ADVANCE_TO_MAIN", 20_000, 55);
            transfer(main, advance, "MAIN_TO_ADVANCE", 5_000, 53);
            withdrawal(merchant, 30_000, "PAID", 50);
            withdrawal(main, 10_000, "PAID", 45);
            withdrawal(customer, 15_000, "PAID", 40);
            withdrawal(customer, 5_000, "REJECTED", 35);
            withdrawal(main, 5_000, "CANCELLED", 30);
            withdrawal(merchant, 20_000, "PROCESSING", 25);
            withdrawal(merchant, 50_000, "PENDING", 20);
            withdrawal(main, 10_000, "PENDING", 15);
            withdrawal(customer, 20_000, "PENDING", 10);

            // These two orders predate V30. Leave any reassigned or already handled order intact.
            assign("2b2b2b2b-2b2b-2b2b-2b2b-2b2b2b2b2b2b", "API-SMOKE-ASSIGNED-001", DRIVER);
            assign("d0d0d0d0-0004-0004-0004-d0d0d0d0d004", "ORD20260331002", SECOND_DRIVER);
        }

        private void assign(String id, String code, UUID driver) {
            db.update("""
                    UPDATE orders SET driver_user_id = ?
                    WHERE id = ? AND order_code = ? AND status = 'ASSIGNED' AND driver_user_id IS NULL
                      AND batch_id IS NULL AND payment_method = 'COD' AND payment_status = 'UNPAID'
                    """, driver, UUID.fromString(id), code);
        }

        private Wallet wallet(UUID user, String role, String type, String number) {
            UUID id = UUID.randomUUID();
            db.update("""
                    INSERT INTO wallet_accounts(id, owner_user_id, owner_role, wallet_type, balance, updated_at)
                    VALUES (?, ?, ?, ?, 0, ?)
                    """, id, user, role, type, now.minusHours(6));
            return new Wallet(id, user, role,
                    db.queryForObject("SELECT full_name FROM users WHERE id = ?", String.class, user), number);
        }

        private void entry(Wallet wallet, String type, int delta, OffsetDateTime time, String key,
                           UUID order, UUID counterparty, UUID refundSource) {
            db.update("UPDATE wallet_accounts SET balance = balance + ?, updated_at = ? WHERE id = ?",
                    delta, time, wallet.id());
            db.update("""
                    INSERT INTO wallet_transactions(id, wallet_id, transaction_type, amount, balance_after,
                        order_id, counterparty_id, operation_key, description, created_at,
                        payment_transaction_id, refund_actor, refund_reason)
                    SELECT ?, id, ?, ?, balance, ?, ?, ?, ?, ?, ?, ?, ? FROM wallet_accounts WHERE id = ?
                    """, UUID.randomUUID(), type, Math.abs(delta), order, counterparty, key, "DEMO49 " + type, time,
                    refundSource, refundSource == null ? null : "system",
                    refundSource == null ? null : "Demo delivery failed", wallet.id());
        }

        private void topUp(Wallet wallet, int amount, String ref) {
            UUID id = UUID.randomUUID();
            db.update("""
                    INSERT INTO wallet_top_ups(id, wallet_id, amount, gateway_transaction_ref,
                        gateway_transaction_no, status, created_at, completed_at)
                    VALUES (?, ?, ?, ?, ?, 'COMPLETED', ?, ?)
                    """, id, wallet.id(), amount, ref, ref + "-TX", now.minusMinutes(302), now.minusMinutes(300));
            entry(wallet, "VNPAY_TOPUP", amount, now.minusMinutes(300), "vnpay-topup:" + id, null, null, null);
        }

        private void transfer(Wallet from, Wallet to, String type, int amount, int minutesAgo) {
            String key = "wallet-transfer:" + UUID.randomUUID();
            OffsetDateTime time = now.minusMinutes(minutesAgo);
            entry(from, type, -amount, time, key + ":debit", null, DRIVER, null);
            entry(to, type, amount, time, key + ":credit", null, DRIVER, null);
        }

        private void order(String code, UUID menuId, boolean online, boolean failed, int minutesAgo) {
            UUID id = UUID.randomUUID();
            int price = db.queryForObject("""
                    SELECT m.price FROM menu_items m JOIN restaurants r ON r.id = m.restaurant_id
                    WHERE m.id = ? AND r.owner_user_id = ?
                    """, java.math.BigDecimal.class, menuId, MERCHANT).intValueExact();
            int total = price + FEE;
            int commission = price * 15 / 100;
            int proceeds = price - commission;
            String method = online ? "VNPAY" : "COD";
            String payment = failed ? (online ? "REFUNDED" : "FAILED") : "PAID";
            OffsetDateTime placed = now.minusMinutes(minutesAgo);
            OffsetDateTime pickup = placed.plusMinutes(12);
            OffsetDateTime ended = placed.plusMinutes(28);
            db.update("""
                    INSERT INTO orders(id, order_code, customer_user_id, idempotency_key, restaurant_id,
                        driver_user_id, status, delivery_address, delivery_latitude, delivery_longitude,
                        subtotal_amount, delivery_fee, total_amount, payment_method, payment_status,
                        commission_amount, shipping_fee_margin_amount, platform_profit_amount,
                        cancel_reason, placed_at, completed_at)
                    SELECT ?, ?, ?, ?, restaurant_id, ?, ?, 'Demo, Quận 1, TP. Hồ Chí Minh', 10.779, 106.698,
                           ?, ?, ?, ?, ?, ?, 0, ?, ?, ?, ?
                    FROM menu_items WHERE id = ?
                    """, id, code, CUSTOMER, code, DRIVER, failed ? "FAILED" : "SUCCESS", price, FEE, total,
                    method, payment, commission, commission, failed ? "Demo delivery failed" : null,
                    placed, failed ? null : ended, menuId);
            db.update("""
                    INSERT INTO order_items(id, order_id, menu_item_id, menu_item_name_snapshot,
                        unit_price_snapshot, quantity, line_total)
                    SELECT ?, ?, id, name, ?, 1, ? FROM menu_items WHERE id = ?
                    """, UUID.randomUUID(), id, price, price, menuId);
            db.update("""
                    INSERT INTO order_payments(id, order_id, payment_method, payment_status, amount,
                        paid_at, external_ref, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), id, method, payment, total,
                    online ? placed.plusMinutes(1) : failed ? null : ended, online ? code + "-TX" : null, placed);

            if (online) {
                UUID paymentId = UUID.randomUUID();
                String date = placed.withOffsetSameInstant(ZoneOffset.ofHours(7))
                        .format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
                db.update("""
                        INSERT INTO payment_transactions(id, order_id, payment_method, gateway, gateway_txn_ref,
                            gateway_txn_no, amount, currency, status, transaction_date, created_at, updated_at, completed_at)
                        VALUES (?, ?, 'VNPAY', 'VNPAY', ?, ?, ?, 'VND', ?, ?, ?, ?, ?)
                        """, paymentId, id, code, code + "-TX", total, failed ? "REFUNDED" : "COMPLETED",
                        date, placed, failed ? ended : placed.plusMinutes(1), placed.plusMinutes(1));
                db.update("""
                        INSERT INTO wallet_order_credits(order_id, driver_user_id, merchant_user_id,
                            merchant_credit_amount, driver_earning_amount, driver_earning_paid, picked_up_at, driver_paid_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        """, id, DRIVER, MERCHANT, proceeds, failed ? 0 : FEE, !failed, pickup, failed ? null : ended);
                entry(merchant, "ONLINE_MERCHANT_CREDIT", proceeds, pickup,
                        "online-pickup:" + id + ":merchant", id, DRIVER, null);
                if (failed) {
                    entry(customer, "CUSTOMER_REFUND", total, ended,
                            "customer-refund:" + paymentId, id, null, paymentId);
                } else {
                    entry(main, "DELIVERY_EARNING", FEE, ended,
                            "online-delivery:" + id + ":driver", id, null, null);
                }
            } else {
                db.update("""
                        INSERT INTO cod_wallet_advances(order_id, driver_user_id, merchant_user_id, advance_wallet_debit,
                            merchant_wallet_credit, platform_fee_amount, status, picked_up_at, refunded_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, id, DRIVER, MERCHANT, price, proceeds, commission, failed ? "REFUNDED" : "ACTIVE",
                        pickup, failed ? ended : null);
                entry(advance, "COD_ADVANCE", -price, pickup, "cod-pickup:" + id + ":driver", id, MERCHANT, null);
                entry(merchant, "COD_MERCHANT_CREDIT", proceeds, pickup,
                        "cod-pickup:" + id + ":merchant", id, DRIVER, null);
                if (failed) entry(advance, "COD_ADVANCE_REFUND", price, ended,
                        "cod-failure-refund:" + id, id, null, null);
            }
        }

        private void withdrawal(Wallet wallet, int amount, String status, int minutesAgo) {
            UUID request = UUID.randomUUID();
            OffsetDateTime requested = now.minusMinutes(minutesAgo);
            boolean paid = status.equals("PAID");
            boolean started = paid || status.equals("PROCESSING");
            boolean rejected = status.equals("REJECTED");
            boolean cancelled = status.equals("CANCELLED");
            OffsetDateTime resolved = paid || rejected || cancelled ? requested.plusMinutes(3) : null;
            String ref = "DEMO49-" + wallet.role() + "-" + status;
            db.update("""
                    INSERT INTO wallet_withdrawal_requests(id, wallet_id, owner_user_id, owner_role, amount,
                        bank_code, bank_name, account_name, account_number, status, requested_at, transfer_started_at,
                        transfer_started_by, processed_at, processed_by, rejection_reason, idempotency_key)
                    VALUES (?, ?, ?, ?, ?, 'DEMO', 'Ngân hàng mô phỏng Foodya', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, request, wallet.id(), wallet.owner(), wallet.role(), amount, wallet.name(), wallet.number(),
                    status, requested, started ? requested.plusMinutes(1) : null, started ? ADMIN : null,
                    resolved, cancelled ? wallet.owner() : resolved == null ? null : ADMIN,
                    rejected ? "Demo account details need correction" : null, ref);
            entry(wallet, "WITHDRAWAL_REQUESTED", -amount, requested, "withdrawal:" + request, null, null, null);
            if (rejected || cancelled) {
                entry(wallet, "WITHDRAWAL_" + status, amount, resolved,
                        (cancelled ? "withdrawal-cancelled:" : "withdrawal-rejected:") + request, null, null, null);
            }
            if (paid) {
                db.update("""
                        INSERT INTO wallet_transfer_receipts(id, withdrawal_request_id, recipient_user_id,
                            recipient_role, recipient_name, bank_code, bank_name, account_name, account_number,
                            amount, bank_transaction_id, note, recorded_by, transferred_at, created_at)
                        SELECT ?, id, owner_user_id, owner_role, account_name, bank_code, bank_name, account_name,
                               account_number, amount, ?, 'DEMO49 - giao dịch mô phỏng', processed_by, processed_at, processed_at
                        FROM wallet_withdrawal_requests WHERE id = ?
                        """, UUID.randomUUID(), ref + "-TX", request);
            }
        }
    }
}
