package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Enables pgvector for ai_catalog_chunks on PostgreSQL-compatible databases.
 * This migration no-ops for non-PostgreSQL engines (e.g., H2 tests).
 *
 * <p><strong>No approximate index.</strong> The ivfflat index (lists = 100, default
 * probes = 1) that used to live here scanned one list out of a hundred — worse than useless
 * at this corpus size, where an exact sequential scan over the 768-dim column is both faster
 * and exact. Because pgvector post-filters ANN results, a restrictive WHERE clause under an
 * ANN index can also silently underfill the result set.
 *
 * <p><strong>Reintroduction threshold and plan</strong>: introduce an approximate index
 * (HNSW) only when the chunk count exceeds ~10,000. When you do:
 * <ul>
 *   <li>set {@code hnsw.ef_search} to cover the restrictive-filter case;</li>
 *   <li>use iterative scan (pgvector ≥ 0.8) so filtered queries can keep scanning until the
 *       LIMIT is filled instead of post-filtering an underfilled candidate set;</li>
 *   <li>do NOT "fix" recall by raising ivfflat probes toward 100 — that is a sequential scan
 *       wearing a hat.</li>
 * </ul>
 */
public class V15__enable_pgvector_for_ai_rag extends BaseJavaMigration {

    private static final String[] POSTGRES_SQL = new String[] {
        "CREATE EXTENSION IF NOT EXISTS vector",
        "ALTER TABLE ai_catalog_chunks ADD COLUMN IF NOT EXISTS embedding vector(768)",
        "UPDATE ai_catalog_chunks SET embedding = CAST(embedding_text AS vector) "
            + "WHERE embedding IS NULL AND embedding_text IS NOT NULL AND embedding_text <> ''",
        // No ANN index below ~10k chunks (see class note): exact scan is faster and exact.
        "DROP INDEX IF EXISTS ai_catalog_chunks_embedding_ivfflat_idx",
        "ANALYZE ai_catalog_chunks"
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
        } catch (SQLException ex) {
            return false;
        }
    }
}
