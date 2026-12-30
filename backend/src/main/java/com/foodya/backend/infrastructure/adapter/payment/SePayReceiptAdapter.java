package com.foodya.backend.infrastructure.adapter.payment;

import com.foodya.backend.application.dto.PaymentGatewayDtos.SePayTransfer;
import com.foodya.backend.application.ports.out.SePayReceiptPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.function.Supplier;

@Component
public class SePayReceiptAdapter implements SePayReceiptPort {
    private final JdbcTemplate jdbc;

    public SePayReceiptAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public Verdict processOnce(SePayTransfer t, Supplier<Verdict> decide) {
        int claimed = jdbc.update("""
                INSERT INTO sepay_transfer_receipts(event_id, payment_code, reference_code, booked_at, amount, verdict)
                VALUES (?, ?, ?, ?, ?, 'RECEIVED') ON CONFLICT DO NOTHING
                """, t.eventId(), t.code(), t.reference(), t.bookedAt(), t.amount());
        if (claimed == 0) {
            String previous = jdbc.queryForObject(
                    "SELECT verdict FROM sepay_transfer_receipts WHERE event_id = ?", String.class, t.eventId());
            return Verdict.valueOf(previous);
        }
        Verdict verdict = decide.get();
        // Webhooks use numeric IDs, API v2 uses UUIDs. Link one counterpart only, under the
        // order lock, so a delayed webhook confirms the same credit without a second settlement.
        if (verdict == Verdict.ALREADY_SETTLED && t.reference() != null && !t.reference().isBlank()
                && t.bookedAt() != null && !t.bookedAt().isBlank()) {
            String otherSource = t.eventId().startsWith("api:") ? "webhook:%" : "api:%";
            int matched = jdbc.update("""
                    UPDATE sepay_transfer_receipts SET counterpart = ?
                    WHERE verdict = 'PAID' AND counterpart IS NULL AND event_id LIKE ?
                      AND payment_code = ? AND reference_code = ? AND booked_at = ? AND amount = ?
                    """, t.eventId(), otherSource, t.code(), t.reference(), t.bookedAt(), t.amount());
            if (matched == 1) verdict = Verdict.MATCHED;
        }
        jdbc.update("UPDATE sepay_transfer_receipts SET verdict = ? WHERE event_id = ?", verdict.name(), t.eventId());
        return verdict;
    }
}
