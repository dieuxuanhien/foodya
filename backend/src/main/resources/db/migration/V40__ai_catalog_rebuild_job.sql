-- Single-row lock/lease for catalog index rebuilds. A trigger updates the row to RUNNING
-- atomically; only one worker can hold the row, so concurrent triggers coalesce instead of
-- interleaving. The lease expires so a crashed worker cannot wedge the rebuild forever.
CREATE TABLE IF NOT EXISTS ai_catalog_rebuild_job (
    id BIGINT PRIMARY KEY,
    job_id UUID,
    status VARCHAR(16) NOT NULL,
    started_at TIMESTAMP,
    locked_until TIMESTAMP
);

INSERT INTO ai_catalog_rebuild_job (id, job_id, status)
SELECT 1, NULL, 'IDLE'
WHERE NOT EXISTS (SELECT 1 FROM ai_catalog_rebuild_job WHERE id = 1);
