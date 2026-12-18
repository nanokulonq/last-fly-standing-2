-- Preserve the saved fire rate and the former fixed rates for other elements.
UPDATE defense_balance
SET settings = json_remove(json_insert(settings,
    '$.fire[0].attacksPerSecond', json_extract(settings, '$.attacksPerSecond'),
    '$.fire[1].attacksPerSecond', json_extract(settings, '$.attacksPerSecond'),
    '$.fire[2].attacksPerSecond', json_extract(settings, '$.attacksPerSecond'),
    '$.fire[3].attacksPerSecond', json_extract(settings, '$.attacksPerSecond')
), '$.attacksPerSecond')
WHERE json_type(settings, '$.attacksPerSecond') IS NOT NULL;

-- Leave fire-only saves for the normal startup seed of the other three arrays.
UPDATE defense_balance
SET settings = json_insert(settings,
    '$.water[0].attacksPerSecond', 1.0, '$.water[1].attacksPerSecond', 1.0,
    '$.water[2].attacksPerSecond', 1.0, '$.water[3].attacksPerSecond', 1.0,
    '$.electric[0].attacksPerSecond', 0.5, '$.electric[1].attacksPerSecond', 0.5,
    '$.electric[2].attacksPerSecond', 0.5, '$.electric[3].attacksPerSecond', 0.5,
    '$.frost[0].attacksPerSecond', 1.0, '$.frost[1].attacksPerSecond', 1.0,
    '$.frost[2].attacksPerSecond', 1.0, '$.frost[3].attacksPerSecond', 1.0
)
WHERE json_type(settings, '$.water') = 'array';
