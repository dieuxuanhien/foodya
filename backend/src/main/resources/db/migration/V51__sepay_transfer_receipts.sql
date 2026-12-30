ALTER TABLE orders DROP CONSTRAINT IF EXISTS orders_payment_method_ck;
ALTER TABLE orders ADD CONSTRAINT orders_payment_method_ck
    CHECK (payment_method IN ('COD', 'VNPAY', 'SEPAY'));
ALTER TABLE order_payments DROP CONSTRAINT IF EXISTS order_payments_method_ck;
ALTER TABLE order_payments ADD CONSTRAINT order_payments_method_ck
    CHECK (payment_method IN ('COD', 'VNPAY', 'SEPAY'));

-- One decision per webhook or API transaction, including mismatches for manual reconciliation.
CREATE TABLE sepay_transfer_receipts (
    event_id VARCHAR(48) PRIMARY KEY,
    booked_at VARCHAR(19),
    counterpart VARCHAR(48) UNIQUE,
    payment_code VARCHAR(64),
    reference_code TEXT,
    amount NUMERIC(20, 2),
    verdict VARCHAR(32) NOT NULL,
    received_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX sepay_receipt_code_idx ON sepay_transfer_receipts(payment_code);
