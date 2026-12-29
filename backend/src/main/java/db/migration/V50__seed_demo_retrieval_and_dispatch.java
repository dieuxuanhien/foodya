package db.migration;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.text.Normalizer;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Static demo data, scoped to the original V12 accounts. Never opens a driver session or posts money. */
public class V50__seed_demo_retrieval_and_dispatch extends BaseJavaMigration {
    private static final UUID SHOP = UUID.fromString("16161616-1616-1616-1616-161616161616");
    private static final UUID CATEGORY = UUID.fromString("17171717-1717-1717-1717-171717171717");
    private static final UUID DRIVER = UUID.fromString("14141414-1414-1414-1414-141414141414");
    private static final UUID CUSTOMER = UUID.fromString("15151515-1515-1515-1515-151515151515");
    private static final UUID BATCH = id(10);
    private static final UUID SESSION = id(11);
    private static final UUID CANCELLED = id(12);
    private static final ObjectMapper JSON = new ObjectMapper();

    private static UUID id(int number) {
        return UUID.fromString("50000000-0050-4050-8050-%012d".formatted(number));
    }

    @Override
    public void migrate(Context context) throws Exception {
        if ("false".equalsIgnoreCase(context.getConfiguration().getPlaceholders().get("walletdemo"))) return;
        var db = new JdbcTemplate(new SingleConnectionDataSource(context.getConnection(), true));
        if (db.queryForObject("""
                SELECT COUNT(*) FROM restaurants r
                JOIN users u ON u.id = r.owner_user_id
                JOIN menu_categories c ON c.restaurant_id = r.id
                WHERE r.id = ? AND c.id = ? AND u.username = 'api_merchant' AND u.role = 'MERCHANT'
                  AND u.status = 'ACTIVE' AND u.deleted_at IS NULL AND r.status = 'ACTIVE' AND c.is_active
                """, Integer.class, SHOP, CATEGORY) != 1) return;

        dish(db, 1, "Phở gà xé", "Shredded chicken pho", 42000,
                "Bánh phở, thịt gà xé, hành lá và nước mắm.", List.of("fish"));
        dish(db, 2, "Phở bò tái", "Rare beef pho", 58000,
                "Bánh phở, bò tái, hành lá và nước tương.", List.of("soy", "gluten"));
        dish(db, 3, "Phở bò trộn", "Dry beef pho", 68000,
                "Bánh phở trộn thịt bò, đậu phộng rang và nước tương.", List.of("peanut", "soy", "gluten"));
        dish(db, 4, "Phở gà đặc biệt", "Special chicken pho", 79000,
                "Bánh phở, thịt gà và nước dùng đặc biệt của quán.", List.of("unknown"));

        // A closed example uses the V49 delivery and one cancelled order. Keep IDs,
        // amounts, ledger entries, pickup time and completion time from V49 intact.
        var originals = db.query("""
                SELECT o.id, o.placed_at, o.completed_at, r.latitude, r.longitude,
                       o.delivery_latitude, o.delivery_longitude
                FROM orders o JOIN restaurants r ON r.id = o.restaurant_id
                JOIN users d ON d.id = o.driver_user_id JOIN users c ON c.id = o.customer_user_id
                WHERE o.order_code = 'DEMO49-COD' AND o.idempotency_key = 'DEMO49-COD'
                  AND o.status = 'SUCCESS' AND o.completed_at IS NOT NULL AND o.batch_id IS NULL
                  AND d.id = ? AND d.username = 'api_delivery' AND c.id = ? AND c.username = 'api_customer'
                  AND r.id = ? AND r.latitude IS NOT NULL AND r.longitude IS NOT NULL
                  AND NOT EXISTS (SELECT 1 FROM batch_order_items i WHERE i.order_id = o.id)
                """, (rs, n) -> new Original(rs.getObject(1, UUID.class), rs.getObject(2, OffsetDateTime.class),
                rs.getObject(3, OffsetDateTime.class), rs.getDouble(4), rs.getDouble(5),
                rs.getDouble(6), rs.getDouble(7)), DRIVER, CUSTOMER, SHOP);
        if (originals.size() == 1) history(db, originals.getFirst());
    }

    private record Original(UUID id, OffsetDateTime placed, OffsetDateTime completed,
                            double shopLat, double shopLng, double lat, double lng) {}

    private void dish(JdbcTemplate db, int index, String name, String english, int price, String description,
                      List<String> allergens) throws JsonProcessingException {
        String metadata = JSON.writeValueAsString(Map.of("nameVi", name, "nameEn", english,
                "descriptionVi", description, "ingredients", List.of(description.replace(".", "").split(", ")),
                "allergens", allergens, "cuisineType", "vietnamese", "mealTypes", List.of("breakfast", "lunch"),
                "servingSize", "1 bowl", "spicyLevel", 0, "seasonSuitability", List.of("rainy")));
        String text = Normalizer.normalize((name + " " + english + " " + description).toLowerCase(Locale.ROOT),
                Normalizer.Form.NFD).replaceAll("\\p{M}+", "").replace('đ', 'd').replaceAll("[.,]", "");
        db.update("""
                INSERT INTO menu_items(id, restaurant_id, category_id, name, description, price, is_active,
                    is_available, metadata, search_text, created_at, updated_at)
                VALUES (?,?,?,?,?,?,TRUE,TRUE,?,?,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
                """, id(index), SHOP, CATEGORY, name, description, price, metadata, text);
    }

    private void history(JdbcTemplate db, Original o) throws JsonProcessingException {
        OffsetDateTime start = o.placed().plusMinutes(2);
        OffsetDateTime pickup = o.placed().plusMinutes(12);
        if (!o.completed().isAfter(pickup)) return;
        String pickups = JSON.writeValueAsString(List.of(stop(o.id(), 0, o.shopLat(), o.shopLng(), 600, 300),
                stop(CANCELLED, 2, o.shopLat(), o.shopLng(), 1920, 300)));
        String deliveries = JSON.writeValueAsString(List.of(stop(o.id(), 1, o.lat(), o.lng(), 1560, 180),
                stop(CANCELLED, 3, 10.781, 106.702, 2460, 180)));
        db.update("""
                INSERT INTO driver_online_sessions(id, driver_user_id, status, started_at, ended_at, last_heartbeat,
                    active_order_count, max_concurrent_orders, created_at)
                VALUES (?,?,'OFFLINE',?,?,?,0,2,?)
                """, SESSION, DRIVER, o.placed(), o.completed(), o.completed(), o.placed());
        db.update("""
                INSERT INTO order_batches(id, driver_user_id, session_id, status, pickup_sequence, delivery_sequence,
                    solver_metadata, created_at, started_at, completed_at)
                VALUES (?,?,?,'PARTIAL',?,?,'{"source":"DEMO50","num_orders":2}',?,?,?)
                """, BATCH, DRIVER, SESSION, pickups, deliveries, start, pickup, o.completed());
        db.update("""
                UPDATE orders SET batch_id=?, batch_pickup_index=0, batch_delivery_index=0, estimated_delivery_at=?
                WHERE id=? AND batch_id IS NULL
                """, BATCH, start.plusSeconds(1560), o.id());
        db.update("""
                INSERT INTO orders(id, order_code, customer_user_id, idempotency_key, restaurant_id, driver_user_id,
                    status, delivery_address, delivery_latitude, delivery_longitude, subtotal_amount, delivery_fee,
                    total_amount, payment_method, payment_status, commission_amount, shipping_fee_margin_amount,
                    platform_profit_amount, cancel_reason, placed_at, batch_id, batch_pickup_index, batch_delivery_index,
                    estimated_delivery_at)
                VALUES (?, 'DEMO50-CANCELLED', ?, 'DEMO50-CANCELLED', ?, ?, 'CANCELLED',
                    'Điểm giao mẫu, Quận 1', 10.781, 106.702, 42000, 15000, 57000, 'COD', 'UNPAID',
                    6300, 0, 6300, 'Khách hủy trước khi tài xế lấy món', ?, ?, 1, 1, ?)
                """, CANCELLED, CUSTOMER, SHOP, DRIVER, o.placed().plusSeconds(30), BATCH, start.plusSeconds(2460));
        db.update("""
                INSERT INTO order_items(id, order_id, menu_item_id, menu_item_name_snapshot, unit_price_snapshot,
                    quantity, line_total) SELECT ?, ?, id, name, price, 1, price FROM menu_items WHERE id=?
                """, id(13), CANCELLED, id(1));
        db.update("""
                INSERT INTO order_payments(id, order_id, payment_method, payment_status, amount, created_at)
                VALUES (?,?,'COD','UNPAID',57000,?)
                """, id(14), CANCELLED, o.placed().plusSeconds(30));
        db.update("""
                INSERT INTO batch_order_items(id, batch_id, order_id, pickup_index, delivery_index, estimated_pickup_at,
                    estimated_delivery_at, actual_pickup_at, actual_delivery_at, item_status, created_at)
                VALUES (?,?,?,0,0,?,?,?,?,'DELIVERED',?), (?,?,?,1,1,?,?,NULL,NULL,'FAILED',?)
                """, id(15), BATCH, o.id(), start.plusSeconds(600), start.plusSeconds(1560), pickup, o.completed(),
                start, id(16), BATCH, CANCELLED, start.plusSeconds(1920), start.plusSeconds(2460), start);
    }

    private Map<String, Object> stop(UUID orderId, int index, double lat, double lng, int eta, int service) {
        return Map.of("orderId", orderId, "routeIndex", index, "lat", lat, "lng", lng,
                "estimatedArrivalSec", eta, "serviceTimeSec", service);
    }
}
