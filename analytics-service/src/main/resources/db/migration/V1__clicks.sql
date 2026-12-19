CREATE TABLE analytics.receipts (
    event_id uuid PRIMARY KEY,
    received_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE analytics.totals (
    code varchar(64) PRIMARY KEY,
    clicks bigint NOT NULL,
    last_click timestamptz NOT NULL
);
