-- Internal Foodya wallets, COD advances, withdrawal requests and external transfer receipts.

CREATE TABLE IF NOT EXISTS wallet_accounts (
    id                 UUID PRIMARY KEY,
    owner_user_id      UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    owner_role         VARCHAR(16) NOT NULL,
    wallet_type        VARCHAR(16) NOT NULL,
    balance            NUMERIC(14, 2) NOT NULL DEFAULT 0,
    updated_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT wallet_owner_role_ck CHECK (owner_role IN ('MERCHANT', 'DRIVER')),
    CONSTRAINT wallet_type_role_ck CHECK (
        (owner_role = 'MERCHANT' AND wallet_type = 'MERCHANT') OR
        (owner_role = 'DRIVER' AND wallet_type IN ('MAIN', 'ADVANCE'))
    ),
    CONSTRAINT wallet_balance_nonnegative_ck CHECK (balance >= 0),
    CONSTRAINT wallet_owner_type_uq UNIQUE (owner_user_id, wallet_type)
);

CREATE TABLE IF NOT EXISTS wallet_transactions (
    id                 UUID PRIMARY KEY,
    wallet_id          UUID NOT NULL REFERENCES wallet_accounts(id) ON DELETE RESTRICT,
    transaction_type   VARCHAR(32) NOT NULL,
    amount             NUMERIC(14, 2) NOT NULL,
    balance_after      NUMERIC(14, 2) NOT NULL,
    order_id           UUID,
    counterparty_id    UUID,
    operation_key      VARCHAR(160) NOT NULL UNIQUE,
    description        VARCHAR(500),
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT wallet_tx_amount_positive_ck CHECK (amount > 0),
    CONSTRAINT wallet_tx_balance_nonnegative_ck CHECK (balance_after >= 0)
);
CREATE INDEX IF NOT EXISTS idx_wallet_tx_wallet_created ON wallet_transactions(wallet_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_wallet_tx_order ON wallet_transactions(order_id);

CREATE TABLE IF NOT EXISTS wallet_order_credits (
    order_id               UUID PRIMARY KEY REFERENCES orders(id) ON DELETE RESTRICT,
    driver_user_id         UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    merchant_user_id       UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    merchant_credit_amount NUMERIC(14, 2) NOT NULL,
    driver_earning_amount  NUMERIC(14, 2) NOT NULL DEFAULT 0,
    driver_earning_paid    BOOLEAN NOT NULL DEFAULT FALSE,
    picked_up_at           TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    driver_paid_at         TIMESTAMP WITH TIME ZONE,
    CONSTRAINT wallet_order_credit_amounts_ck CHECK (merchant_credit_amount >= 0 AND driver_earning_amount >= 0)
);

CREATE TABLE IF NOT EXISTS wallet_top_ups (
    id                    UUID PRIMARY KEY,
    wallet_id             UUID NOT NULL REFERENCES wallet_accounts(id) ON DELETE RESTRICT,
    amount                NUMERIC(14, 2) NOT NULL,
    gateway_transaction_ref VARCHAR(100) NOT NULL UNIQUE,
    gateway_transaction_no  VARCHAR(100),
    status                VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    created_at            TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at          TIMESTAMP WITH TIME ZONE,
    CONSTRAINT wallet_topup_amount_positive_ck CHECK (amount > 0),
    CONSTRAINT wallet_topup_status_ck CHECK (status IN ('PENDING', 'COMPLETED', 'FAILED'))
);

CREATE TABLE IF NOT EXISTS wallet_withdrawal_requests (
    id                 UUID PRIMARY KEY,
    wallet_id          UUID NOT NULL REFERENCES wallet_accounts(id) ON DELETE RESTRICT,
    owner_user_id      UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    owner_role         VARCHAR(16) NOT NULL,
    amount             NUMERIC(14, 2) NOT NULL,
    bank_code          VARCHAR(32) NOT NULL,
    bank_name          VARCHAR(120) NOT NULL,
    account_name       VARCHAR(160) NOT NULL,
    account_number     VARCHAR(64) NOT NULL,
    status             VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    requested_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    transfer_started_at TIMESTAMP WITH TIME ZONE,
    transfer_started_by UUID REFERENCES users(id) ON DELETE SET NULL,
    processed_at       TIMESTAMP WITH TIME ZONE,
    processed_by       UUID REFERENCES users(id) ON DELETE SET NULL,
    rejection_reason   VARCHAR(500),
    CONSTRAINT wallet_withdrawal_amount_positive_ck CHECK (amount > 0),
    CONSTRAINT wallet_withdrawal_role_ck CHECK (owner_role IN ('MERCHANT', 'DRIVER')),
    CONSTRAINT wallet_withdrawal_status_ck CHECK (status IN ('PENDING', 'PROCESSING', 'PAID', 'REJECTED', 'CANCELLED'))
);
CREATE INDEX IF NOT EXISTS idx_wallet_withdrawal_status_time ON wallet_withdrawal_requests(status, requested_at DESC);
CREATE INDEX IF NOT EXISTS idx_wallet_withdrawal_owner_time ON wallet_withdrawal_requests(owner_user_id, requested_at DESC);

CREATE TABLE IF NOT EXISTS wallet_transfer_receipts (
    id                    UUID PRIMARY KEY,
    withdrawal_request_id UUID NOT NULL UNIQUE REFERENCES wallet_withdrawal_requests(id) ON DELETE RESTRICT,
    recipient_user_id     UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    recipient_role        VARCHAR(16) NOT NULL,
    recipient_name        VARCHAR(160) NOT NULL,
    bank_code             VARCHAR(32) NOT NULL,
    bank_name             VARCHAR(120) NOT NULL,
    account_name          VARCHAR(160) NOT NULL,
    account_number        VARCHAR(64) NOT NULL,
    amount                NUMERIC(14, 2) NOT NULL,
    bank_transaction_id   VARCHAR(120) NOT NULL UNIQUE,
    note                  VARCHAR(500),
    recorded_by           UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    transferred_at        TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at            TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT wallet_receipt_role_ck CHECK (recipient_role IN ('MERCHANT', 'DRIVER', 'CUSTOMER')),
    CONSTRAINT wallet_receipt_amount_positive_ck CHECK (amount > 0)
);

-- The COD hold is funded from the driver's advance wallet at pickup. Merchant receives its
-- net share in the Foodya wallet; commission + shipping margin remain with Foodya.
CREATE TABLE IF NOT EXISTS cod_wallet_advances (
    order_id                 UUID PRIMARY KEY REFERENCES orders(id) ON DELETE RESTRICT,
    driver_user_id           UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    merchant_user_id         UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    advance_wallet_debit     NUMERIC(14, 2) NOT NULL,
    merchant_wallet_credit   NUMERIC(14, 2) NOT NULL,
    platform_fee_amount      NUMERIC(14, 2) NOT NULL,
    status                   VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    picked_up_at             TIMESTAMP WITH TIME ZONE NOT NULL,
    refunded_at              TIMESTAMP WITH TIME ZONE,
    CONSTRAINT cod_advance_amounts_ck CHECK (advance_wallet_debit > 0 AND merchant_wallet_credit >= 0 AND platform_fee_amount >= 0),
    CONSTRAINT cod_advance_status_ck CHECK (status IN ('ACTIVE', 'REFUNDED'))
);
