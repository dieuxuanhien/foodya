package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.Statement;

/**
 * Removes the ivfflat index that earlier deployments created from V15. Editing V15 alone
 * cannot reach databases where that version already ran, so the drop is repeated here as an
 * idempotent, PostgreSQL-only migration.
 *
 * <p>At the current corpus size (tens of chunks) an exact sequential scan over the 768-dim
 * vector column is faster and exact. Reintroduce an approximate index only above ~10,000
 * chunks; see V15 for the HNSW / ef_search / iterative-scan plan.
 *
 * No-ops on non-PostgreSQL engines (H2 tests), matching the other pgvector migrations.
 */
public class V41__drop_ivfflat_index_below_ann_threshold extends BaseJavaMigration {

    private static final String[] POSTGRES_SQL = new String[] {
        "DROP INDEX IF EXISTS ai_catalog_chunks_embedding_ivfflat_idx"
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
