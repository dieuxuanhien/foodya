-- Per-answer retrieval trace: which candidates retrieval produced (with scores), which
-- identifiers were returned, whether the deterministic fallback fired, token usage and
-- generation latency. Stored as TEXT for H2 compatibility; the payload contains no user or
-- model prose, only identifiers and numbers.
ALTER TABLE ai_chat_histories ADD COLUMN IF NOT EXISTS retrieval_trace TEXT;
