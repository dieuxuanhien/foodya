package com.foodya.backend.infrastructure.adapter.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodya.backend.application.exception.ConflictException;
import com.foodya.backend.application.ports.out.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Component
public class PayoutJobsAdapter implements PayoutJobsPort {
    private final JdbcTemplate db;
    private final WalletPort wallets;
    private final ObjectMapper json;

    public PayoutJobsAdapter(JdbcTemplate db, WalletPort wallets, ObjectMapper json) {
        this.db = db;
        this.wallets = wallets;
        this.json = json;
    }

    public WalletPort.Withdrawal withdrawal(UUID id) { return wallets.findWithdrawal(id); }

    @Transactional
    public void start(UUID id, UUID actor, SePayPayoutPort.Route route) {
        if (db.queryForObject("SELECT count(*) FROM users WHERE id=? AND role='ADMIN' AND status='ACTIVE' AND deleted_at IS NULL",
                Integer.class, actor) != 1) throw new ConflictException("Missing active payout administrator");
        var request = wallets.beginWithdrawalTransfer(id, actor);
        db.update("""
                INSERT INTO sepay_payout_jobs(withdrawal_id,source_id,source_number,destination_id,recipient_number,amount,actor,reference)
                VALUES(?,?,?,?,?,?,?,?)
                """, id, route.source().id(),route.source().number(),route.recipient().id(),route.recipient().number(),
                request.amount(),actor,"FP" + id.toString().replace("-","").toUpperCase(java.util.Locale.ROOT));
    }

    @Transactional
    public Job claim(UUID id, int limit, boolean manual) {
        int count = db.update("""
                UPDATE sepay_payout_jobs SET attempts=attempts+1,retry_after=?
                WHERE withdrawal_id=? AND attempts < ? AND (retry_after IS NULL OR retry_after <= CURRENT_TIMESTAMP)
                AND EXISTS(SELECT 1 FROM wallet_withdrawal_requests WHERE id=? AND status='PROCESSING')
                """,OffsetDateTime.now().plusMinutes(3),id,manual ? Integer.MAX_VALUE : limit,id);
        if (count != 1) return null;
        return db.queryForObject("SELECT * FROM sepay_payout_jobs WHERE withdrawal_id=?", (rs,n) ->
                new Job(id, rs.getObject("source_id",UUID.class),rs.getObject("destination_id",UUID.class),
                        rs.getObject("actor",UUID.class),rs.getString("reference"),rs.getObject("debit_id",UUID.class),
                        rs.getObject("credit_id",UUID.class)), id);
    }

    public void record(UUID id, UUID transaction, boolean incoming) {
        String column = incoming ? "credit_id" : "debit_id";
        if (db.update("UPDATE sepay_payout_jobs SET " + column + "=? WHERE withdrawal_id=? AND " + column + " IS NULL",
                transaction,id) != 1) throw new ConflictException("Movement already recorded");
    }

    public void release(UUID id) {
        db.update("UPDATE sepay_payout_jobs SET retry_after=NULL WHERE withdrawal_id=?", id);
    }

    public List<UUID> due(int limit) {
        return db.queryForList("""
                SELECT j.withdrawal_id FROM sepay_payout_jobs j JOIN wallet_withdrawal_requests w ON w.id=j.withdrawal_id
                WHERE w.status='PROCESSING' AND attempts < ? AND (retry_after IS NULL OR retry_after <= CURRENT_TIMESTAMP)
                ORDER BY w.requested_at LIMIT 10
                """,UUID.class,limit);
    }

    // Retain signed webhook observations independently. Only authenticated transaction lookup settles the job.
    public boolean acknowledge(byte[] body) {
        try {
            var event = json.readTree(body);
            String ref = event.path("content").asText("");
            String key = event.path("id").asText("");
            String direction = event.path("transferType").asText("");
            if (!ref.matches("FP[0-9A-F]{32}") || !key.matches("[1-9][0-9]{0,18}")
                    || !List.of("in","out").contains(direction)) return false;
            String column = direction.equals("in") ? "credit_webhook" : "debit_webhook";
            String account = direction.equals("in") ? "recipient_number" : "source_number";
            return db.update("UPDATE sepay_payout_jobs SET " + column + "=? WHERE reference=? AND " + account
                    + "=? AND amount=? AND (" + column + " IS NULL OR " + column + "=?)",key,ref,
                    event.path("accountNumber").asText(), new BigDecimal(event.path("transferAmount").asText()),key) == 1;
        } catch (IOException | NumberFormatException e) { return false; }
    }
}
