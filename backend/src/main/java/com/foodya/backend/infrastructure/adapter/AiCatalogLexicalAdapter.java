package com.foodya.backend.infrastructure.adapter;

import com.foodya.backend.application.dto.AiCatalogLexicalHit;
import com.foodya.backend.application.dto.AiCatalogSearchQuery;
import com.foodya.backend.application.ports.out.AiCatalogLexicalPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Lexical retrieval with word-level trigram similarity over the accent-normalised
 * {@code menu_items.search_text}.
 *
 * <p>{@code word_similarity} (the {@code %> operator, backed by the GIN trigram index from
 * migration V39) compares the whole query against <em>words</em> of the document. Whole-document
 * {@code similarity()} between a long chunk and a short query is systematically near zero, which
 * is why this adapter never uses it for ordering.
 *
 * <p>The query side is normalised with {@code unaccent(lower(...))} so a dish typed without
 * diacritics matches accented content; the stored search text is already accent-normalised by
 * migration V38 and the enrichment rebuild path.
 */
@Component
public class AiCatalogLexicalAdapter implements AiCatalogLexicalPort {

    private static final Logger LOG = LoggerFactory.getLogger(AiCatalogLexicalAdapter.class);
    private static final int MAX_QUERY_TOKENS = 12;
    private static final int MAX_QUERY_CHARS = 120;

    private final JdbcTemplate jdbcTemplate;

    public AiCatalogLexicalAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public boolean isReady() {
        // Requires PostgreSQL with the unaccent extension (migration V44). H2 test profiles and
        // a database missing the extension both degrade to vector-only rather than failing.
        try {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(1) FROM pg_extension WHERE extname = ?",
                    Integer.class,
                    "unaccent"
            );
            return count != null && count > 0;
        } catch (DataAccessException ex) {
            return false;
        }
    }

    @Override
    public List<AiCatalogLexicalHit> search(String queryText, AiCatalogSearchQuery query) {
        if (queryText == null || queryText.isBlank() || query == null) {
            return List.of();
        }
        if (!isReady()) {
            return List.of();
        }

        // The lexical signal is a typo-tolerance aid, not a search engine: cap how much of the
        // turn is compared so a long prose turn cannot dominate word_similarity.
        String sanitized = sanitize(queryText);
        if (sanitized.isBlank()) {
            return List.of();
        }

        AiCatalogSearchFilterSql.FilterClause filters = AiCatalogSearchFilterSql.build(query);
        String sql = """
                SELECT mi.id AS menu_item_id,
                       word_similarity(foodya_unaccent(lower(?)), foodya_unaccent(lower(mi.search_text))) AS similarity
                FROM menu_items mi
                JOIN restaurants r ON r.id = mi.restaurant_id
                WHERE mi.search_text IS NOT NULL
                  AND foodya_unaccent(lower(mi.search_text)) %> foodya_unaccent(lower(?))
                """ + filters.sql() + """
                ORDER BY similarity DESC, mi.id
                LIMIT ?
                """;

        List<Object> params = new ArrayList<>(filters.params().size() + 3);
        params.add(sanitized);
        params.add(sanitized);
        params.addAll(filters.params());
        params.add(query.limit());

        try {
            return jdbcTemplate.query(
                    sql,
                    (rs, rowNum) -> new AiCatalogLexicalHit(
                            UUID.fromString(rs.getString("menu_item_id")),
                            rs.getDouble("similarity")
                    ),
                    params.toArray()
            );
        } catch (DataAccessException ex) {
            // The lexical path is an optional ranking signal; a missing unaccent extension or
            // trigram operator degrades retrieval to vector-only, loudly.
            LOG.warn("Lexical trigram query failed; retrieval continues without the lexical "
                    + "signal (degraded): {}", ex.getMessage());
            return List.of();
        }
    }

    private static String sanitize(String queryText) {
        String lowered = queryText.toLowerCase(java.util.Locale.ROOT).trim();
        String[] tokens = lowered.split("[^\\p{L}\\p{Nd}]+");
        StringBuilder kept = new StringBuilder();
        int used = 0;
        for (String token : tokens) {
            if (token.isBlank()) {
                continue;
            }
            if (used >= MAX_QUERY_TOKENS || kept.length() + token.length() + 1 > MAX_QUERY_CHARS) {
                break;
            }
            if (kept.length() > 0) {
                kept.append(' ');
            }
            kept.append(token);
            used++;
        }
        return kept.toString();
    }
}
