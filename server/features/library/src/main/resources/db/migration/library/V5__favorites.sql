CREATE TABLE library.favorites (
    user_id UUID NOT NULL,
    media_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, media_id)
);
CREATE INDEX ix_favorites_user_created ON library.favorites (user_id, created_at DESC, media_id);
