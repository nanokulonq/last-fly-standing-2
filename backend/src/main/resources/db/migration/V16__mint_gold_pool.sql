-- Replace coin half-width and bonus critical damage. Keep each tier's damage, rate, cost and range.
UPDATE defense_balance
SET settings = json_set(settings,
    '$.dual.MINT[0].effectRadius', 150, '$.dual.MINT[0].skillDamage', 0,
    '$.dual.MINT[1].effectRadius', 150, '$.dual.MINT[1].skillDamage', 0,
    '$.dual.MINT[2].effectRadius', 150, '$.dual.MINT[2].skillDamage', 0,
    '$.dual.MINT[3].effectRadius', 150, '$.dual.MINT[3].skillDamage', 0)
WHERE json_array_length(settings, '$.dual.MINT') = 4 AND json_type(settings, '$.mintPool') IS NULL;
