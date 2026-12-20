CREATE TABLE IF NOT EXISTS processed_patient_event (
    event_id UUID PRIMARY KEY,
    patient_id UUID NOT NULL,
    event_type VARCHAR(32) NOT NULL,
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX IF NOT EXISTS patient_event_occurred_at ON processed_patient_event (occurred_at);
