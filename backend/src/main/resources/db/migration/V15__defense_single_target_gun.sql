-- Preserve edited gun stats while retiring the piercing geometry and target counts.
UPDATE defense_balance
SET settings = json_remove(settings,
    '$.physical[0].targets', '$.physical[0].effectRadius',
    '$.physical[1].targets', '$.physical[1].effectRadius',
    '$.physical[2].targets', '$.physical[2].effectRadius',
    '$.physical[3].targets', '$.physical[3].effectRadius')
WHERE json_type(settings, '$.physical') = 'array';
