ALTER TABLE meta_progress ADD COLUMN symbiote_heart_healing INTEGER NOT NULL DEFAULT 0 CHECK (symbiote_heart_healing BETWEEN 0 AND 10000);
ALTER TABLE meta_progress ADD COLUMN symbiote_healing INTEGER NOT NULL DEFAULT 0 CHECK (symbiote_healing BETWEEN 0 AND 50000);
ALTER TABLE meta_progress ADD COLUMN symbiote_hearts INTEGER NOT NULL DEFAULT 0 CHECK (symbiote_hearts BETWEEN 0 AND 500);
ALTER TABLE meta_progress ADD COLUMN selected_symbiote TEXT NOT NULL DEFAULT 'LIFE_FORCE' CHECK (selected_symbiote IN ('LIFE_FORCE','LEECH','INSATIABLE','NUTRIENTS','OVERGROWTH'));
