CREATE SCHEMA IF NOT EXISTS catalog;

CREATE TABLE catalog.media_items (
    id UUID PRIMARY KEY,
    provider VARCHAR(20) NOT NULL,
    external_id VARCHAR(100) NOT NULL,
    media_type VARCHAR(20) NOT NULL,
    title VARCHAR(200) NOT NULL,
    total_units INTEGER NOT NULL,
    external_rating DOUBLE PRECISION,
    created_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT uq_catalog_media_provider_external_id UNIQUE (provider, external_id),
    CONSTRAINT ck_catalog_media_provider CHECK (provider IN ('TMDB', 'ANILIST')),
    CONSTRAINT ck_catalog_media_type CHECK (media_type IN ('MOVIE', 'SERIES', 'ANIME')),
    CONSTRAINT ck_catalog_media_title CHECK (char_length(title) BETWEEN 1 AND 200 AND title = btrim(title)),
    CONSTRAINT ck_catalog_media_external_id CHECK (char_length(external_id) BETWEEN 1 AND 100 AND external_id = btrim(external_id)),
    CONSTRAINT ck_catalog_media_total_units CHECK (total_units >= 1),
    CONSTRAINT ck_catalog_movie_units CHECK (media_type <> 'MOVIE' OR total_units = 1),
    CONSTRAINT ck_catalog_external_rating CHECK (external_rating IS NULL OR external_rating BETWEEN 0 AND 10)
);

CREATE INDEX ix_catalog_media_type ON catalog.media_items (media_type);
CREATE INDEX ix_catalog_media_title_lower ON catalog.media_items (lower(title));
