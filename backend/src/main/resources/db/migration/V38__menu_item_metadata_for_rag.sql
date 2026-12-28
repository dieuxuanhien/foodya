-- Enriched menu metadata for retrieval. Columns are added as TEXT rather than JSONB so the
-- same migration runs on H2 (tests) and PostgreSQL; a PostgreSQL-only Java migration adds the
-- JSON access and trigram indexes.
ALTER TABLE menu_items ADD COLUMN IF NOT EXISTS metadata TEXT;

-- Accent-normalised, lowercased search text used by the lexical retrieval path.
ALTER TABLE menu_items ADD COLUMN IF NOT EXISTS search_text TEXT;

-- SHA-256 of the generated chunk text, so a rebuild can skip unchanged items.
ALTER TABLE ai_catalog_chunks ADD COLUMN IF NOT EXISTS content_hash VARCHAR(64);

UPDATE menu_items
SET search_text = lower(coalesce(name, '') || ' ' || coalesce(description, ''))
WHERE search_text IS NULL;
