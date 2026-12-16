CREATE TABLE catalog.rating_contributions (
    entry_id UUID PRIMARY KEY,
    media_id UUID NOT NULL,
    aggregate_version BIGINT NOT NULL CHECK (aggregate_version >= 0),
    rating INTEGER CHECK (rating BETWEEN 1 AND 10),
    deleted BOOLEAN NOT NULL
);
CREATE INDEX ix_rating_contributions_media ON catalog.rating_contributions (media_id) WHERE NOT deleted AND rating IS NOT NULL;
