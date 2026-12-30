CREATE TABLE defense_statistics (
    user_id INTEGER PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    max_wave INTEGER NOT NULL DEFAULT 0 CHECK (max_wave >= 0),
    total_waves INTEGER NOT NULL DEFAULT 0 CHECK (total_waves >= 0),
    damage REAL NOT NULL DEFAULT 0 CHECK (damage >= 0),
    gold REAL NOT NULL DEFAULT 0 CHECK (gold >= 0),
    catches INTEGER NOT NULL DEFAULT 0 CHECK (catches >= 0),
    matches INTEGER NOT NULL DEFAULT 0 CHECK (matches >= 0)
);
