CREATE SCHEMA IF NOT EXISTS library;

CREATE TABLE library.library_items (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    media_id UUID NOT NULL,
    status VARCHAR(20) NOT NULL,
    progress INTEGER NOT NULL,
    rating INTEGER,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT uq_library_user_media UNIQUE (user_id, media_id),
    CONSTRAINT ck_library_status CHECK (
        status IN ('PLANNED', 'IN_PROGRESS', 'ON_HOLD', 'COMPLETED', 'DROPPED')
    ),
    CONSTRAINT ck_library_progress CHECK (progress >= 0),
    CONSTRAINT ck_library_rating CHECK (rating IS NULL OR rating BETWEEN 1 AND 10),
    CONSTRAINT ck_library_timestamps CHECK (updated_at >= created_at)
);

CREATE INDEX ix_library_user_updated ON library.library_items (user_id, updated_at DESC);
CREATE INDEX ix_library_user_status ON library.library_items (user_id, status);
