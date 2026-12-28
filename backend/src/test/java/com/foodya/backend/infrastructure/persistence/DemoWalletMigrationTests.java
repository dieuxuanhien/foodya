package com.foodya.backend.infrastructure.persistence;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DemoWalletMigrationTests {

    @Test
    void walletDemoBalancesMatchEveryPostingAndPaidRequestsHaveMatchingReceipts() {
        var source = new DriverManagerDataSource("jdbc:h2:mem:demo_" + UUID.randomUUID()
                + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "sa", "");
        var flyway = Flyway.configure().dataSource(source).load();
        flyway.migrate();
        assertThat(flyway.migrate().migrationsExecuted).isZero();

        var db = new JdbcTemplate(source);
        assertThat(db.queryForList("""
                SELECT concat(u.username, '/', w.wallet_type, '/', cast(w.balance AS integer))
                FROM wallet_accounts w JOIN users u ON u.id = w.owner_user_id
                """, String.class)).containsExactlyInAnyOrder(
                "api_delivery/MAIN/10000", "api_delivery/ADVANCE/396000",
                "delivery_user/MAIN/0", "delivery_user/ADVANCE/50000",
                "api_merchant/MERCHANT/127800", "api_customer/CUSTOMER/25000");
        assertThat(db.queryForObject("""
                SELECT count(*) FROM (
                    SELECT t.balance_after, sum(CASE
                        WHEN t.transaction_type IN ('COD_ADVANCE','WITHDRAWAL_REQUESTED')
                          OR (t.transaction_type = 'MAIN_TO_ADVANCE' AND w.wallet_type = 'MAIN')
                          OR (t.transaction_type = 'ADVANCE_TO_MAIN' AND w.wallet_type = 'ADVANCE')
                        THEN -t.amount ELSE t.amount END)
                        OVER (PARTITION BY w.id ORDER BY t.created_at) expected_balance
                    FROM wallet_transactions t JOIN wallet_accounts w ON w.id = t.wallet_id
                ) x WHERE balance_after <> expected_balance
                """, Integer.class)).isZero();
        assertThat(db.queryForObject("""
                SELECT count(*) FROM wallet_transfer_receipts r JOIN wallet_withdrawal_requests q
                ON q.id = r.withdrawal_request_id WHERE q.status = 'PAID' AND r.amount = q.amount
                AND r.recipient_user_id = q.owner_user_id AND r.account_number = q.account_number
                AND r.bank_transaction_id LIKE 'DEMO49-%'
                """, Integer.class)).isEqualTo(3);
        assertThat(db.queryForObject("""
                SELECT count(*) FROM wallet_transactions t JOIN payment_transactions p ON p.id = t.payment_transaction_id
                WHERE p.status = 'REFUNDED' AND t.transaction_type = 'CUSTOMER_REFUND'
                AND t.amount = p.amount AND t.order_id = p.order_id
                """, Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject("""
                SELECT count(*) FROM orders o JOIN wallet_accounts w ON w.owner_user_id = o.driver_user_id
                WHERE o.status = 'ASSIGNED' AND w.wallet_type = 'ADVANCE' AND
                    ((o.order_code = 'ORD20260331002' AND w.balance < o.subtotal_amount + o.shipping_fee_margin_amount)
                    OR (o.order_code = 'API-SMOKE-ASSIGNED-001' AND w.balance >= o.subtotal_amount + o.shipping_fee_margin_amount))
                """, Integer.class)).isEqualTo(2);
    }
}
