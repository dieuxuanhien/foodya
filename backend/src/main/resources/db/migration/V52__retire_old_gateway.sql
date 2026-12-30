-- Keep historical financial records distinguishable. Only synthetic demo payments become SePay fixtures.
ALTER TABLE orders DROP CONSTRAINT IF EXISTS orders_payment_method_ck;
ALTER TABLE order_payments DROP CONSTRAINT IF EXISTS order_payments_method_ck;
UPDATE orders SET payment_method = CASE WHEN order_code IN ('DEMO49-ONLINE','DEMO49-REFUND')
    THEN 'SEPAY' ELSE 'LEGACY_ONLINE' END WHERE payment_method='VNPAY';
UPDATE order_payments SET payment_method = (SELECT payment_method FROM orders WHERE id=order_payments.order_id)
    WHERE payment_method='VNPAY';
UPDATE payment_transactions SET gateway='LEGACY_ONLINE', payment_method='LEGACY_ONLINE',
    payment_url=NULL, return_url=NULL, status=CASE WHEN status IN ('PENDING','PROCESSING') THEN 'CANCELLED' ELSE status END
    WHERE gateway='VNPAY';
UPDATE payment_transactions SET gateway='SEPAY', payment_method='SEPAY'
    WHERE gateway='LEGACY_ONLINE' AND gateway_txn_ref IN ('DEMO49-ONLINE','DEMO49-REFUND');
UPDATE wallet_transactions SET transaction_type=CASE WHEN description LIKE 'DEMO49 %'
    THEN 'SEPAY_TOPUP' ELSE 'LEGACY_TOPUP' END WHERE transaction_type='VNPAY_TOPUP';
UPDATE wallet_top_ups SET status='FAILED' WHERE status='PENDING' AND gateway_transaction_ref NOT LIKE 'FDW%';
ALTER TABLE orders ADD CONSTRAINT orders_payment_method_ck CHECK (payment_method IN ('COD','SEPAY','LEGACY_ONLINE'));
ALTER TABLE order_payments ADD CONSTRAINT order_payments_method_ck CHECK (payment_method IN ('COD','SEPAY','LEGACY_ONLINE'));
