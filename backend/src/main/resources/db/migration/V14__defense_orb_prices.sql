-- Purchase order has no element mapping. Startup supplies the new price list.
UPDATE defense_balance
SET settings = json_remove(settings,
    '$.elementals.FIRE.cost', '$.elementals.WATER.cost',
    '$.elementals.ELECTRIC.cost', '$.elementals.FROST.cost')
WHERE json_type(settings, '$.elementals') = 'object';
