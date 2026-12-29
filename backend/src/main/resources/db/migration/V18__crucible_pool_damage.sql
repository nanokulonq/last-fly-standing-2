-- A pool used to inherit the impact burn. Preserve each saved tier when separating the two.
UPDATE defense_balance SET settings = json_set(settings,
    '$.dual.CRUCIBLE[0].skillDamage', json_extract(settings, '$.dual.CRUCIBLE[0].burnDamage'),
    '$.dual.CRUCIBLE[1].skillDamage', json_extract(settings, '$.dual.CRUCIBLE[1].burnDamage'),
    '$.dual.CRUCIBLE[2].skillDamage', json_extract(settings, '$.dual.CRUCIBLE[2].burnDamage'),
    '$.dual.CRUCIBLE[3].skillDamage', json_extract(settings, '$.dual.CRUCIBLE[3].burnDamage'))
WHERE json_array_length(settings, '$.dual.CRUCIBLE') = 4;
