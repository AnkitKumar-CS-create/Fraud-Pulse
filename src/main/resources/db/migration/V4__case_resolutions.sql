CREATE TABLE case_resolutions (
    transaction_id VARCHAR(64) PRIMARY KEY REFERENCES audit_log(transaction_id),
    disposition VARCHAR(10) NOT NULL CHECK (disposition IN ('APPROVED', 'BLOCKED')),
    analyst_note VARCHAR(500) NOT NULL,
    resolved_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
