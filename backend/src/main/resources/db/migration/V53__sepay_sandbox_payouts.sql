-- A withdrawal reserves wallet funds once. Each simulated bank movement has its own receipt.
CREATE TABLE sepay_payout_jobs (
    withdrawal_id UUID PRIMARY KEY REFERENCES wallet_withdrawal_requests(id) ON DELETE CASCADE,
    source_id UUID NOT NULL,
    source_number VARCHAR(64) NOT NULL,
    destination_id UUID NOT NULL,
    recipient_number VARCHAR(64) NOT NULL,
    amount NUMERIC(20,2) NOT NULL CHECK (amount > 0),
    actor UUID NOT NULL REFERENCES users(id),
    reference VARCHAR(40) NOT NULL UNIQUE,
    attempts INTEGER NOT NULL DEFAULT 0,
    retry_after TIMESTAMP WITH TIME ZONE,
    debit_id UUID UNIQUE,
    credit_id UUID UNIQUE,
    debit_webhook VARCHAR(32) UNIQUE,
    credit_webhook VARCHAR(32) UNIQUE,
    CHECK(source_id <> destination_id),
    CHECK(credit_id IS NULL OR debit_id IS NOT NULL)
);
