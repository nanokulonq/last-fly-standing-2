CREATE TABLE player_statistics (
    user_id INTEGER PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    max_wave INTEGER NOT NULL DEFAULT 0 CHECK (max_wave >= 0),
    total_waves INTEGER NOT NULL DEFAULT 0 CHECK (total_waves >= 0),
    damage REAL NOT NULL DEFAULT 0 CHECK (damage >= 0),
    deaths INTEGER NOT NULL DEFAULT 0 CHECK (deaths >= 0),
    kills INTEGER NOT NULL DEFAULT 0 CHECK (kills >= 0)
);
