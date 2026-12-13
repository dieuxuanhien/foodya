package com.foodya.backend.infrastructure.adapter;

import com.foodya.backend.application.ports.out.AiCatalogRebuildLockPort;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Single-row job lock for catalog rebuilds.
 *
 * <p>The lock is a row in {@code ai_catalog_rebuild_job} (id = 1). Acquisition is a conditional
 * UPDATE, so the database decides the winner atomically across processes. A lease bounds how
 * long a crashed worker can block the next trigger.
 */
@Component
public class AiCatalogRebuildLockAdapter implements AiCatalogRebuildLockPort {

    private static final long LEASE_MINUTES = 30;

    private final JdbcTemplate jdbcTemplate;

    public AiCatalogRebuildLockAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public boolean tryAcquire(UUID jobId) {
        try {
            LocalDateTime now = LocalDateTime.now();
            int updated = jdbcTemplate.update(
                    """
                    UPDATE ai_catalog_rebuild_job
                    SET status = 'RUNNING', job_id = ?, started_at = ?, locked_until = ?
                    WHERE id = 1
                      AND (status <> 'RUNNING' OR locked_until IS NULL OR locked_until < ?)
                    """,
                    jobId,
                    now,
                    now.plusMinutes(LEASE_MINUTES),
                    now
            );
            return updated == 1;
        } catch (DataAccessException ex) {
            return false;
        }
    }

    @Override
    public Optional<UUID> currentJobId() {
        try {
            List<String> jobIds = jdbcTemplate.query(
                    """
                    SELECT job_id FROM ai_catalog_rebuild_job
                    WHERE id = 1 AND status = 'RUNNING' AND job_id IS NOT NULL
                    """,
                    (rs, rowNum) -> rs.getString("job_id")
            );
            return jobIds.isEmpty() ? Optional.empty() : Optional.of(UUID.fromString(jobIds.get(0)));
        } catch (DataAccessException ex) {
            return Optional.empty();
        }
    }

    @Override
    public void release(UUID jobId) {
        try {
            jdbcTemplate.update(
                    """
                    UPDATE ai_catalog_rebuild_job
                    SET status = 'IDLE', locked_until = NULL
                    WHERE id = 1 AND job_id = ?
                    """,
                    jobId
            );
        } catch (DataAccessException ignored) {
            // The lease expires on its own; a failed release must not break the worker.
        }
    }
}
