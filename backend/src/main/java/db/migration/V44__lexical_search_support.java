package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.Statement;

/**
 * PostgreSQL-only support objects for lexical retrieval:
 *
 * <ul>
 *   <li>the {@code unaccent} extension, used to normalise both the query and stored text;</li>
 *   <li>an {@code IMMUTABLE} wrapper so the accent-normalised expression is indexable —
 *       {@code unaccent} itself is {@code STABLE} and cannot appear directly in an index
 *       definition;</li>
 *   <li>a GIN trigram index over the accent-normalised {@code search_text}.</li>
 * </ul>
 *
 * No-ops on non-PostgreSQL engines (H2 tests), matching the existing pgvector and trigram
 * migrations. The query side is also accent-normalised, so a dish typed without diacritics
 * matches accented content.
 */
public class V44__lexical_search_support extends BaseJavaMigration {

    private static final String[] POSTGRES_SQL = new String[] {
        "CREATE EXTENSION IF NOT EXISTS pg_trgm",
        "CREATE EXTENSION IF NOT EXISTS unaccent",

        // unaccent() is STABLE; wrap it so it can be used in an index expression. The
        // dictionary is fixed, so treating the result as immutable is safe for this usage.
        "CREATE OR REPLACE FUNCTION foodya_unaccent(text) RETURNS text "
            + "LANGUAGE sql IMMUTABLE PARALLEL SAFE "
            + "AS $$ SELECT public.unaccent('public.unaccent'::regdictionary, $1) $$",

        "CREATE INDEX IF NOT EXISTS menu_items_search_text_unaccent_trgm_idx "
            + "ON menu_items USING GIN (foodya_unaccent(lower(search_text)) gin_trgm_ops)"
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
