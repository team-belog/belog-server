ALTER TABLE bill_log_bill_items
    DROP CHECK chk_bill_log_bill_items_amount;

ALTER TABLE bill_log_bill_items
    ADD CONSTRAINT chk_bill_log_bill_items_amount CHECK (amount >= 0);
