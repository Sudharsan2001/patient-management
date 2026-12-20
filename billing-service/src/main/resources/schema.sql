CREATE TABLE IF NOT EXISTS billing_account (
    patient_id UUID PRIMARY KEY,
    account_id UUID NOT NULL UNIQUE
);
