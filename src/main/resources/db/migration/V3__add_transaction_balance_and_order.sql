ALTER TABLE transactions
    ADD COLUMN balance NUMERIC(14, 2),
    ADD COLUMN row_order INTEGER;
