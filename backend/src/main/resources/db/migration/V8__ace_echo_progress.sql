CREATE TABLE meta_progress_echo (
    user_id INTEGER PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    slow_ticks INTEGER NOT NULL DEFAULT 0 CHECK (slow_ticks BETWEEN 0 AND 180000),
    shots INTEGER NOT NULL DEFAULT 0 CHECK (shots BETWEEN 0 AND 10000),
    selected TEXT NOT NULL DEFAULT 'FROST' CHECK (selected IN ('FROST','TRAIL','BEAM','WINTER_BEAM','SNOW','SNOW_II')),
    symbiote_heart_healing INTEGER NOT NULL DEFAULT 0 CHECK (symbiote_heart_healing BETWEEN 0 AND 10000),
    symbiote_healing INTEGER NOT NULL DEFAULT 0 CHECK (symbiote_healing BETWEEN 0 AND 50000),
    symbiote_hearts INTEGER NOT NULL DEFAULT 0 CHECK (symbiote_hearts BETWEEN 0 AND 500),
    selected_symbiote TEXT NOT NULL DEFAULT 'LIFE_FORCE' CHECK (selected_symbiote IN ('LIFE_FORCE','LEECH','INSATIABLE','NUTRIENTS','OVERGROWTH')),
    volt_full_ticks INTEGER NOT NULL DEFAULT 0 CHECK (volt_full_ticks BETWEEN 0 AND 90000),
    volt_dash_charges INTEGER NOT NULL DEFAULT 0 CHECK (volt_dash_charges BETWEEN 0 AND 1500),
    selected_volt TEXT NOT NULL DEFAULT 'CAPACITOR' CHECK (selected_volt IN ('CAPACITOR','ARC_CANNON','RETURN_CURRENT','STATIC_FIELD','BREAKDOWN')),
    ace_hits INTEGER NOT NULL DEFAULT 0 CHECK (ace_hits BETWEEN 0 AND 2000),
    ace_full_ticks INTEGER NOT NULL DEFAULT 0 CHECK (ace_full_ticks BETWEEN 0 AND 90000),
    ace_full_hits INTEGER NOT NULL DEFAULT 0 CHECK (ace_full_hits BETWEEN 0 AND 10000),
    selected_ace TEXT NOT NULL DEFAULT 'INERTIA' CHECK (selected_ace IN
        ('INERTIA','AUTO_AIM','TRACER_BELT','ZEROED_TARGET','WIDE_FRONT','KINETIC_ECHO','COORDINATED_VOLLEY','COORDINATED_VOLLEY_II','PARTING_GIFT')),
    ace_dashes INTEGER NOT NULL DEFAULT 0 CHECK (ace_dashes BETWEEN 0 AND 1000),
    ace_dash_hits INTEGER NOT NULL DEFAULT 0 CHECK (ace_dash_hits BETWEEN 0 AND 1000),
    ace_echo_hits INTEGER NOT NULL DEFAULT 0 CHECK (ace_echo_hits BETWEEN 0 AND 2000)
);

INSERT INTO meta_progress_echo(user_id,slow_ticks,shots,selected,symbiote_heart_healing,symbiote_healing,symbiote_hearts,selected_symbiote,
                               volt_full_ticks,volt_dash_charges,selected_volt,ace_hits,ace_full_ticks,ace_full_hits,selected_ace)
SELECT user_id,slow_ticks,shots,selected,symbiote_heart_healing,symbiote_healing,symbiote_hearts,selected_symbiote,
       volt_full_ticks,volt_dash_charges,selected_volt,ace_hits,ace_full_ticks,ace_full_hits,selected_ace
FROM meta_progress;

DROP TABLE meta_progress;
ALTER TABLE meta_progress_echo RENAME TO meta_progress;
