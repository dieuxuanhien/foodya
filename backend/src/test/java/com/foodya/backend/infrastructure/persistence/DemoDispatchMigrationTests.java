package com.foodya.backend.infrastructure.persistence;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodya.backend.domain.value_objects.MenuItemMetadata;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DemoDispatchMigrationTests {
    private final ObjectMapper json = new ObjectMapper();
    private final DriverManagerDataSource source = new DriverManagerDataSource(
            "jdbc:h2:mem:dispatch_" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "sa", "");
    private final JdbcTemplate db = new JdbcTemplate(source);
    private static final String DEMO_ITEMS = " FROM menu_items WHERE CAST(id AS VARCHAR) LIKE '50000000-0050-%'";

    @Test
    void upgradeSeedsOneClosedTripAndSearchableDishes() throws Exception {
        Flyway.configure().dataSource(source).target("49").load().migrate();
        var flyway = Flyway.configure().dataSource(source).target("50").load();
        assertThat(flyway.migrate().migrationsExecuted).isEqualTo(1);
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        assertThat(db.queryForList("SELECT CAST(price AS INTEGER)" + DEMO_ITEMS + " ORDER BY price", Integer.class))
                .containsExactly(42000, 58000, 68000, 79000);
        var tags = db.query("SELECT metadata, search_text" + DEMO_ITEMS + " ORDER BY price", (rs, n) -> {
            assertThat(rs.getString("search_text")).startsWith("pho ");
            return rs.getString("metadata");
        });
        assertThat(json.readValue(tags.get(2), MenuItemMetadata.class).getAllergens()).contains("peanut");
        assertThat(json.readValue(tags.get(3), MenuItemMetadata.class).getAllergens()).containsExactly("unknown");
        var positions = db.queryForObject("""
                SELECT b.pickup_sequence, b.delivery_sequence FROM order_batches b
                JOIN driver_online_sessions s ON s.id = b.session_id
                WHERE b.status='PARTIAL' AND s.status='OFFLINE' AND s.active_order_count=0
                """, (rs, n) -> new String[]{rs.getString(1), rs.getString(2)});
        var pickups = json.readTree(positions[0]);
        var deliveries = json.readTree(positions[1]);
        for (int i = 0; i < 2; i++) {
            assertThat(pickups.get(i).get("routeIndex").intValue()).isEqualTo(i * 2);
            assertThat(deliveries.get(i).get("routeIndex").intValue()).isEqualTo(i * 2 + 1);
            assertThat(pickups.get(i).get("orderId")).isEqualTo(deliveries.get(i).get("orderId"));
        }
        assertThat(db.queryForList("""
                SELECT i.item_status FROM batch_order_items i JOIN orders o ON o.id=i.order_id
                WHERE o.batch_id=i.batch_id ORDER BY i.pickup_index
                """, String.class)).containsExactly("DELIVERED", "FAILED");
    }

    @Test
    void disablingDemoDataDoesNotInsertTripsOrDishes() {
        Flyway.configure().dataSource(source).placeholders(Map.of("walletdemo","false")).load().migrate();
        assertThat(db.queryForObject("SELECT COUNT(*)" + DEMO_ITEMS, Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM order_batches", Integer.class)).isZero();
    }
}
