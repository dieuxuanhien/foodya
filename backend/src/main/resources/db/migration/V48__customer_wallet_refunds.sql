-- A customer receives a Foodya credit for each refunded payment. Only a
-- subsequent withdrawal has a bank transfer and a wallet_transfer_receipt.
ALTER TABLE wallet_accounts DROP CONSTRAINT wallet_owner_role_ck;
ALTER TABLE wallet_accounts ADD CONSTRAINT wallet_owner_role_ck
    CHECK (owner_role IN ('MERCHANT', 'DRIVER', 'CUSTOMER'));
ALTER TABLE wallet_accounts DROP CONSTRAINT wallet_type_role_ck;
ALTER TABLE wallet_accounts ADD CONSTRAINT wallet_type_role_ck CHECK (
    (owner_role = 'CUSTOMER' AND wallet_type = 'CUSTOMER') OR
    (owner_role = 'MERCHANT' AND wallet_type = 'MERCHANT') OR
    (owner_role = 'DRIVER' AND wallet_type IN ('MAIN', 'ADVANCE'))
);

ALTER TABLE wallet_transactions ADD COLUMN payment_transaction_id UUID
    REFERENCES payment_transactions(id) ON DELETE RESTRICT;
ALTER TABLE wallet_transactions ADD COLUMN refund_actor VARCHAR(100);
ALTER TABLE wallet_transactions ADD COLUMN refund_reason TEXT;
ALTER TABLE wallet_transactions ADD CONSTRAINT wallet_refund_source_ck CHECK (
    (transaction_type = 'CUSTOMER_REFUND' AND payment_transaction_id IS NOT NULL
        AND order_id IS NOT NULL AND refund_actor IS NOT NULL)
    OR (transaction_type <> 'CUSTOMER_REFUND' AND payment_transaction_id IS NULL)
);
CREATE UNIQUE INDEX wallet_refund_payment_uq ON wallet_transactions(payment_transaction_id);

ALTER TABLE wallet_withdrawal_requests DROP CONSTRAINT wallet_withdrawal_role_ck;
ALTER TABLE wallet_withdrawal_requests ADD CONSTRAINT wallet_withdrawal_role_ck
    CHECK (owner_role IN ('MERCHANT', 'DRIVER', 'CUSTOMER'));
ALTER TABLE wallet_withdrawal_requests ADD COLUMN idempotency_key VARCHAR(80);
CREATE UNIQUE INDEX wallet_withdrawal_retry_uq ON wallet_withdrawal_requests(owner_user_id, idempotency_key);
ALTER TABLE wallet_transfer_receipts ALTER COLUMN recipient_name TYPE VARCHAR(255);
