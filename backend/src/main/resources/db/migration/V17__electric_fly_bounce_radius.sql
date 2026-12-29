-- Replace the former map-wide default only on tiers that still use it.
UPDATE defense_balance SET settings = json_set(settings, '$.electric[0].effectRadius', 1500)
WHERE json_extract(settings, '$.electric[0].effectRadius') = 5000;

UPDATE defense_balance SET settings = json_set(settings, '$.electric[1].effectRadius', 1500)
WHERE json_extract(settings, '$.electric[1].effectRadius') = 5000;

UPDATE defense_balance SET settings = json_set(settings, '$.electric[2].effectRadius', 1500)
WHERE json_extract(settings, '$.electric[2].effectRadius') = 5000;

UPDATE defense_balance SET settings = json_set(settings, '$.electric[3].effectRadius', 1500)
WHERE json_extract(settings, '$.electric[3].effectRadius') = 5000;
