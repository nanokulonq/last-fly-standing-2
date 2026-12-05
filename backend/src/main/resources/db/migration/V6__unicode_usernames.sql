-- Unicode usernames: SQLite lower() folds ASCII only, so the normalized key is owned by the application.
-- Flyway's migration connection leaves foreign keys disabled, so rebuilding users keeps dependent rows intact.
CREATE TABLE users_v6 (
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
            length(username) BETWEEN 2 AND 20 AND length(username_normalized) BETWEEN 1 AND 80))
);
INSERT INTO users_v6(id,telegram_issuer,telegram_sub,username,username_normalized,role,created_at,last_login_at)
    SELECT id,telegram_issuer,telegram_sub,username,username_normalized,role,created_at,last_login_at FROM users;
DROP TABLE users;
ALTER TABLE users_v6 RENAME TO users;
