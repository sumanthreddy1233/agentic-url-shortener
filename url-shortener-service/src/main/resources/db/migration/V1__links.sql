CREATE TABLE shortener.links (
    code varchar(64) PRIMARY KEY,
    destination text NOT NULL,
    created_at timestamptz NOT NULL,
    expires_at timestamptz,
    active boolean NOT NULL DEFAULT true
);

CREATE TABLE shortener.creation_outbox (
    event_id uuid PRIMARY KEY,
    code varchar(64) NOT NULL REFERENCES shortener.links(code),
    created_at timestamptz NOT NULL
);
CREATE INDEX outbox_order ON shortener.creation_outbox(created_at);
