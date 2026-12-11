ALTER TABLE meta_progress ADD COLUMN queen_companion_hits INTEGER NOT NULL DEFAULT 0 CHECK (queen_companion_hits BETWEEN 0 AND 10000);
ALTER TABLE meta_progress ADD COLUMN queen_empty_hits INTEGER NOT NULL DEFAULT 0 CHECK (queen_empty_hits BETWEEN 0 AND 100);
ALTER TABLE meta_progress ADD COLUMN queen_full_ticks INTEGER NOT NULL DEFAULT 0 CHECK (queen_full_ticks BETWEEN 0 AND 90000);
ALTER TABLE meta_progress ADD COLUMN queen_survived_hits INTEGER NOT NULL DEFAULT 0 CHECK (queen_survived_hits BETWEEN 0 AND 250);
ALTER TABLE meta_progress ADD COLUMN selected_queen TEXT NOT NULL DEFAULT 'BROOD'
    CHECK (selected_queen IN ('BROOD','FOCUS_FIRE','LOCKED_IN','REPLACEMENT','LIVING_ARMOR','LAST_STAND','IMMORTALITY'));
