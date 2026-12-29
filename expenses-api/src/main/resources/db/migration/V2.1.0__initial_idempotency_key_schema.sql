CREATE TABLE IF NOT EXISTS idempotency_key (
    idempotency_key VARCHAR(36) NOT NULL,
    expense_id VARCHAR(26) NOT NULL,
    PRIMARY KEY(idempotency_key),
    FOREIGN KEY(expense_id) REFERENCES expense_id(expense_id)
);
