package com.foodya.backend.application.ports.out;

import com.foodya.backend.application.dto.AiCatalogLexicalHit;
import com.foodya.backend.application.dto.AiCatalogSearchQuery;

import java.util.List;

/**
 * Lexical (trigram) retrieval over the accent-normalised catalog search text. It exists as a
 * port of its own so the fusion step can be measured — and switched off — independently of the
 * vector path.
 *
 * <p>Like the vector port, the query carries every filter; the database applies them before the
 * text-score ordering. There is deliberately no method that accepts a bare query string.
 */
public interface AiCatalogLexicalPort {

    boolean isReady();

    /**
     * Word-level trigram similarity search over {@code menu_items.search_text}, ranked by text
     * score, limited like the vector query. {@code queryText} is already accent-normalised.
     */
    List<AiCatalogLexicalHit> search(String queryText, AiCatalogSearchQuery query);
}
