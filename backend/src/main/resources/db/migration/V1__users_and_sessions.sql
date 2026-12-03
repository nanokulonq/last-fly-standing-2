CREATE TABLE users (
    id INTEGER PRIMARY KEY,
    telegram_issuer TEXT NOT NULL,
    telegram_sub TEXT NOT NULL,
    username TEXT,
    username_normalized TEXT UNIQUE,
    role TEXT NOT NULL DEFAULT 'user' CHECK (role IN ('user', 'admin')),
    created_at INTEGER NOT NULL,
    last_login_at INTEGER NOT NULL,
    UNIQUE (telegram_issuer, telegram_sub),
    CHECK ((username IS NULL AND username_normalized IS NULL) OR
           (username IS NOT NULL AND username_normalized IS NOT NULL AND
            length(username) BETWEEN 2 AND 20 AND username_normalized = lower(username)))
);

CREATE TABLE sessions (
    token_hash TEXT PRIMARY KEY,
    user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    csrf_token TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    expires_at INTEGER NOT NULL
);
CREATE INDEX sessions_expiry ON sessions(expires_at);
CREATE INDEX sessions_user ON sessions(user_id);
