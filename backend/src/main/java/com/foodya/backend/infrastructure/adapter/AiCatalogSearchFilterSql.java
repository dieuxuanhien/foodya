package com.foodya.backend.infrastructure.adapter;

import com.foodya.backend.application.dto.AiCatalogSearchQuery;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds the shared SQL filter clause for catalog retrieval. Both the vector and lexical
 * adapters apply the exact same filters, in the database, before their respective ordering;
 * keeping one builder prevents the two paths from drifting apart.
 */
final class AiCatalogSearchFilterSql {

    private AiCatalogSearchFilterSql() {
    }

    /**
     * Every filter is emitted as a SQL fragment beginning with {@code AND}. When a filter is
     * absent the clause is omitted, but the availability and approval invariants are always
     * present for a customer-facing query.
     */
    static FilterClause build(AiCatalogSearchQuery query) {
        StringBuilder sql = new StringBuilder();
        List<Object> params = new ArrayList<>();

        // A single malformed or empty metadata string must not abort the whole statement: one
        // row with metadata = '' makes CAST(... AS jsonb) throw and takes every candidate in
        // the turn down with it, including the safe ones.
        String metadataJson = "(CASE WHEN mi.metadata IS NULL OR btrim(mi.metadata) = ''"
                + " THEN CAST('{}' AS jsonb) ELSE CAST(mi.metadata AS jsonb) END)";

        if (query.activeOnly()) {
            sql.append(" AND mi.is_active = TRUE")
                    .append(" AND mi.is_available = TRUE")
                    .append(" AND mi.deleted_at IS NULL")
                    .append(" AND r.is_open = TRUE")
                    .append(" AND r.status = 'ACTIVE'");
        }
        if (query.approvedOnly()) {
            sql.append(" AND r.status IN ('ACTIVE', 'APPROVED')");
        }

        if (!query.h3Cells().isEmpty()) {
            sql.append(" AND r.h3_index_res9 IN (");
            appendPlaceholders(sql, query.h3Cells().size());
            sql.append(')');
            params.addAll(query.h3Cells());
        }

        if (query.maxPrice() != null) {
            sql.append(" AND mi.price <= ?");
            params.add(query.maxPrice());
        }

        if (query.minRating() != null) {
            sql.append(" AND r.avg_rating >= ?");
            params.add(query.minRating());
        }

        if (!query.cuisineTypes().isEmpty()) {
            sql.append(" AND (lower(coalesce(").append(metadataJson).append(" ->> 'cuisineType', ")
                    .append(metadataJson).append(" ->> 'cuisine_type')) IN (");
            appendPlaceholders(sql, query.cuisineTypes().size());
            sql.append(") OR lower(r.cuisine_type) IN (");
            appendPlaceholders(sql, query.cuisineTypes().size());
            sql.append("))");
            params.addAll(query.cuisineTypes());
            params.addAll(query.cuisineTypes());
        }

        if (!query.excludedAllergens().isEmpty()) {
            // Allergens are a positive list. An absent, empty or "unknown" list is unsafe and
            // is excluded, matching MenuItemMetadata.containsAnyAllergen on the domain side.
            sql.append(" AND jsonb_typeof(").append(metadataJson).append(" -> 'allergens') = 'array'")
                    .append(" AND jsonb_array_length(").append(metadataJson).append(" -> 'allergens') > 0")
                    .append(" AND NOT EXISTS (")
                    .append("SELECT 1 FROM jsonb_array_elements_text(")
                    .append(metadataJson).append(" -> 'allergens') AS allergen(value) ")
                    .append("WHERE lower(allergen.value) = 'unknown' OR lower(allergen.value) IN (");
            appendPlaceholders(sql, query.excludedAllergens().size());
            sql.append("))");
            params.addAll(query.excludedAllergens());
        }

        // Clause is a plain string, not a text block, so the trailing newline survives and the
        // fragment glues onto surrounding SQL as " AND ...", never "?ORDER BY" — a Java text
        // block drops its final newline, which concatenated this clause directly onto the next
        // keyword and broke every adapter query under Postgres (caught by the rag-eval run).
        return new FilterClause(sql.toString().trim() + " ", params);
    }

    private static void appendPlaceholders(StringBuilder sql, int count) {
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append('?');
        }
    }

    record FilterClause(String sql, List<Object> params) {
    }
}
