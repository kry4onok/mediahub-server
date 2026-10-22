CREATE SCHEMA identity;

CREATE TABLE identity.users
(
    id            UUID         PRIMARY KEY,
    email         VARCHAR(320) NOT NULL,
    display_name  VARCHAR(50)  NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL,

    CONSTRAINT identity_users_email_unique
        UNIQUE (email),
    CONSTRAINT identity_users_email_normalized
        CHECK (email = LOWER(email) AND email = BTRIM(email)),
    CONSTRAINT identity_users_display_name_length
        CHECK (CHAR_LENGTH(display_name) BETWEEN 2 AND 50),
    CONSTRAINT identity_users_display_name_trimmed
        CHECK (display_name = BTRIM(display_name)),
    CONSTRAINT identity_users_password_hash_not_blank
        CHECK (BTRIM(password_hash) <> '')
);
