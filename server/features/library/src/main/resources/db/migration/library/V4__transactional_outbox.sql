CREATE TABLE library.outbox (
    id UUID PRIMARY KEY,
    aggregate_id UUID NOT NULL,
    aggregate_version BIGINT NOT NULL CHECK (aggregate_version >= 0),
    payload JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ,
    claim_token UUID,
    claimed_until TIMESTAMPTZ,
    attempts INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT uq_outbox_aggregate_version UNIQUE (aggregate_id, aggregate_version)
);
CREATE INDEX ix_outbox_pending ON library.outbox (created_at, id) WHERE published_at IS NULL;
