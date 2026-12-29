CREATE TABLE IF NOT EXISTS idempotency_key (
    idempotency_key VARCHAR(255) NOT NULL,
    expense_event_id VARCHAR(26) NOT NULL,
    PRIMARY KEY(idempotency_key),
    FOREIGN KEY(expense_event_id) REFERENCES expense_event_id(expense_event_id)
);
