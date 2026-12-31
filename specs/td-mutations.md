# Tower Defense wave mutations

The optional **Mutation** checkbox belongs to the whole [wave](tower-defense.md#wave-configuration). Rows 1–15 are always unchecked and disabled, including after reordering or deleting rows. Omit their selections from the draft on save. Ignore legacy flags on these rows when loading files or SQLite and reject new saves that enable them. The rotation repeats its flags, so a rotation shorter than 16 rows has no mutations.

[DefenseMutation](../backend/src/main/java/game/DefenseMutation.java) makes one authoritative draw per enabled match wave for the entire room. Start with an empty forecast. At each preparation promote the forecast and draw for the following wave. Disabled waves consume no draw. Repeating the rotation rolls again. Select the category using `ODDS` for the one-based match wave being forecast, independent of the rotation index, then choose uniformly among eligible entries in that category. Room `rules.mutationOdds` supplies the same ordered percentages and inclusive `fromWave` thresholds to the guide and editor.

All groups, doubled releases and Arthur's children use their original wave's mutation. Boss waves remain eligible unless explicitly excluded below. [Mercenaries and their children](td-mercenaries.md), orb summons, portal echoes, drones, eggs, mini Vadims and ghosts receive no wave mutation. Effects on survivors persist across preparations and subsequent waves. Area effects start at wave start and end on that team's last required death, including splits. Overlapping copies of the same area effect do not stack. Wait for every surviving area's releases before advancing on another team's clear of a mutated wave.

## Common

- **Adrenaline** gives +0.7% movement speed per 1% of missing HP.
- **Pack** reduces incoming damage by 5% per living ally within 300 units, up to 35%. **Loner** gives +50% speed and 25% damage reduction with no such allies. Ignore eggs and ghosts.
- **Second Wind** cleanses negative effects and heals 20% of maximum HP on the first nonlethal hit that drops HP below 20%.
- **Thick Hide** reduces the first three damaging hits by 80%.
- **Berserk** doubles damage to the doors. Stele damage is unchanged.
- **Haste** doubles speed for the first five seconds after spawning.
- **Rebound** doubles speed for two seconds following the end of a stun.
- **Heavyweight** gives +50% maximum HP, halves speed and prevents slows, stuns, knockback and freezing.

## Rare

- **Blood Ties** grants each living carrier within 400 units of a death +5% speed and 5% of its base maximum as both current and maximum HP. Keep up to ten stacks for life.
- **Matryoshka** is unavailable if any group contains Arthur. Each final death, including Kirill's second death, releases two small copies at the victim's progress with 25% maximum HP, 150% speed, no model abilities, no further split and no gold or Mint charges. Reserve two slots per original and count all three kills.
- **Phase Shift** prevents targeting and damage for 1.5 seconds every six seconds from spawn. Keep moving. First arrival at the doors permanently ends phasing.
- **Electromagnetic Pulse** adds one charge to the nearest tower on final death. Five charges disable it for three seconds, then it ignores charges for five seconds.
- **Immortal Bond** pairs opposite entrances by release, separately for extra pairs. After innate revival, hold the first fallen partner's slot and defer both death rewards for up to six seconds. If the partner dies in time, settle both. Otherwise revive the first at 50% HP and break the bond permanently. Arthurs that split together pair their corresponding children.
- **Adaptation** uses Greedy Mentor's resistance logic with fixed parameters. Every three consecutive hits of the same elemental type add 15% resistance after the hit, up to 60%. Each hit refreshes its element for ten seconds. Physical and neutral hits break the streak without receiving a reduction.

## Legendary

- **One for All** splits half of a resolved hit equally among other living, vulnerable members of that wave in the same area. With no recipients the target takes the entire hit. Transfers remove HP directly without further sharing or on-hit stacks. Credit actual losses to the attacker.
- **Upside Down** reverses the area's [elemental matchups](tower-defense.md#waves-and-building), including lingering damage, until the team clears the affected wave. Physical and neutral damage stay unchanged.
- **Escort** adds one General Zhukov per entrance alongside the first release, even when doubled. Use the first group's element, speed and ten times its HP with an enlarged Mentor rig and no model abilities. Each living general halves damage taken by other members of that wave from its entrance. Count generals toward clearance with no bounty.
- **Wealth Tax** grants each spawn a shield worth 5% of its HP per complete step of unspent team gold, capped at 100%. The step is 1,000 through wave 19, 5,000 on waves 20–39, 10,000 on waves 40–60 and 25,000 thereafter. Absorb damage before HP loss and damage credit.
- **Apocalypse** independently assigns a uniformly random common mutation at each spawn.

## Positive

- **Gold Rush** doubles the wave's kill bounties before team division. Personal Alchemy income stays unchanged.
- **Fishing Day** doubles the area's reward for casts made during the effect, including rod rescues.
- **Sale** reduces the area's building and upgrade prices by 20%, multiplying any personal discount before rounding once. **Black Friday** refunds 100% of actual spending on sale.
- **Generous Employer** gives each defender a personal [item selection](tower-defense.md#items-and-boss-rewards) on team clearance. Exclude boss waves.

## Presentation and transport

The upper-left panel shows the previewed or active wave and the following wave with numbers, rarity, localized titles and descriptions. Show a plain unmutated entry when only one has a mutation. Hide both rows when neither does. Room snapshots carry sparse `mutation` and `nextMutation` enum names. Use the preview's wave number during preparation. Rejoining and spectating preserve the same forecast.

Areas carry sparse `inverted`, `doubleCatch` and `fullRefund`. Use the actual player discount and tower refund in previews. Towers report nonzero `empCharges` and use the existing disable deadline. Enemy samples add sparse `general`, `phased`, `maxHp` for individual overrides, remaining `barrier`, a shared pair number `bond` and absolute revival deadline `linkUntil`. Reuse the resistance map and small rig flag. Display translucent phased enemies, a separate shield bar and the pair's countdown. All changes remain subject to the [TD snapshot and frame contract](tower-defense.md#network-and-extension-points).
