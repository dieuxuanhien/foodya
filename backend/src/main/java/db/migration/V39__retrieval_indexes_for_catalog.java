package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.Statement;

/**
 * PostgreSQL-only retrieval indexes and invariants for the enriched catalog:
 *
 * <ul>
 *   <li>one chunk per menu item, so a rebuild can never duplicate rows;</li>
 *   <li>a trigram index over the accent-normalised search text;</li>
 *   <li>a JSONB expression index over allergen data.</li>
 * </ul>
 *
 * No-ops on non-PostgreSQL engines (H2 tests), matching the existing pgvector migration.
 */
public class V39__retrieval_indexes_for_catalog extends BaseJavaMigration {

    private static final String[] POSTGRES_SQL = new String[] {
        "CREATE EXTENSION IF NOT EXISTS pg_trgm",

        // Collapse any pre-existing duplicates before enforcing one chunk per menu item.
        "DELETE FROM ai_catalog_chunks a USING ai_catalog_chunks b "
            + "WHERE a.id > b.id AND a.menu_item_id = b.menu_item_id",

        "CREATE UNIQUE INDEX IF NOT EXISTS ai_catalog_chunks_menu_item_uidx "
            + "ON ai_catalog_chunks (menu_item_id)",

        "CREATE INDEX IF NOT EXISTS menu_items_search_text_trgm_idx "
            + "ON menu_items USING GIN (search_text gin_trgm_ops)",

        "CREATE INDEX IF NOT EXISTS menu_items_metadata_allergens_idx "
            + "ON menu_items USING GIN ((CAST(metadata AS jsonb) -> 'allergens'))"
    };

    @Override
    public void migrate(Context context) throws Exception {
        Connection connection = context.getConnection();
        if (!isPostgreSql(connection)) {
            return;
        }

        try (Statement statement = connection.createStatement()) {
            for (String sql : POSTGRES_SQL) {
                statement.execute(sql);
            }
        }
    }

    private static boolean isPostgreSql(Connection connection) {
        try {
            DatabaseMetaData meta = connection.getMetaData();
            String product = meta == null ? null : meta.getDatabaseProductName();
            return product != null && product.toLowerCase().contains("postgresql");
        } catch (Exception ex) {
            return false;
        }
    }
}
