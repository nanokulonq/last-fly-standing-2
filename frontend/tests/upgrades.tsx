import { createRoot } from 'react-dom/client';
import { Arena } from '../src/Arena';
import { UpgradeChoices } from '../src/Upgrades';
import { useGame, world, type Room } from '../src/store';
import type { Progression, UpgradeCard } from '../src/progression';
import { defaultSettings } from '../src/generated/settings.mjs';
import { CENTER_X, CENTER_Y } from '../src/arenaGeometry.mjs';
import { idleKit } from '../src/protocol.mjs';
import { setLanguage, t } from '../src/i18n.mjs';
import '../src/style.css';

const query = new URLSearchParams(location.search);
const queenPath = query.get('queen');
const queenAbility = queenPath === 'offense' ? 'LOCKED_IN' : queenPath === 'defense' ? 'LAST_STAND' : undefined;
setLanguage(query.get('lang') === 'en' ? 'en' : 'ru');
const common: UpgradeCard[] = [
  { id: 'HEAVY_CALIBER', title: 'Heavy Caliber', description: '+10% ordinary projectile damage.', unit: 'HP', current: 1, next: 1.1, stacks: 0, rarity: 'COMMON' },
  { id: 'GOOD_ABSORPTION', title: 'Good Absorption', description: '+15% healing received from hearts and abilities; excludes revival and Rewind.', unit: '%', current: 115, next: 130, stacks: 1, rarity: 'COMMON' },
  { id: 'JET_WINGS', title: 'Jet Wings', description: '+8% dash speed; dash duration and immunity stay unchanged.', unit: 'units/s', current: 1100, next: 1188, stacks: 0, rarity: 'COMMON' },
];
const rare: UpgradeCard[] = [
  { id: 'DEEP_CHILL', title: 'Deep Chill', description: '+0.1 percentage points of boss maximum HP damage per Frost stack consumed by Deep Freeze.', unit: '% boss HP/stack', current: 1, next: 1.1, stacks: 0, rarity: 'RARE' },
  { id: 'PERMAFROST', title: 'Permafrost', description: 'Deep Freeze slow or full freeze lasts 0.5 seconds longer.', unit: 's', current: 5, next: 5.5, stacks: 0, rarity: 'RARE' },
  { id: 'BITTER_COLD', title: 'Bitter Cold', description: '+1% personal boss damage per Frost stack.', unit: '%/stack', current: 0, next: 1, stacks: 0, rarity: 'RARE' },
];
if (query.has('ray')) {
  common.splice(0, 3,
    { id: 'HEAVY_CALIBER', title: 'Heavy Caliber', description: '+10% ray damage per second.', unit: 'HP/s', current: 3, next: 3.3, stacks: 0, rarity: 'COMMON' },
    { id: 'FROST_PULSES', title: 'Frequent Frost', description: '+8% Frost application frequency; does not increase ray DPS.', unit: 'pulses/s', current: 2, next: 2.16, stacks: 0, rarity: 'COMMON' },
    { id: 'WIDE_RAY', title: 'Wide Ray', description: '+10% ray hit width.', unit: 'units', current: 6, next: 6.6, stacks: 0, rarity: 'COMMON' });
  rare.splice(0, 3,
    { id: 'GROWING_COLD', title: 'Growing Cold', description: '+5% ray damage per second of contact, up to +25% per card. Resets after 0.5 seconds without contact. Maximum 10 cards.', unit: '%/s', current: 45, next: 50, stacks: 9, rarity: 'RARE', secondary: { current: 225, next: 250, unit: '% maximum bonus' } },
    { id: 'STRONG_PIERCING', title: 'Strong Piercing', description: '+10 percentage points of ray damage to the second target, up to 100%.', unit: '%', current: 90, next: 100, stacks: 4, rarity: 'RARE' },
    { id: 'BITTER_COLD', title: 'Bitter Cold', description: '+1% personal boss damage per Frost stack.', unit: '%/stack', current: 0, next: 1, stacks: 0, rarity: 'RARE' });
}
if (query.has('leech')) {
  common.splice(0, 3,
    { id: 'HEAVY_CALIBER', title: 'Heavy Caliber', description: '+10% tendril damage per second.', unit: 'HP/s', current: 2, next: 2.2, stacks: 0, rarity: 'COMMON' },
    { id: 'REGENERATIVE_TISSUE', title: 'Regenerative Tissue', description: '+20% tendril self-healing per second, before healing received bonuses.', unit: 'HP/s', current: .6, next: .7, stacks: 1, rarity: 'COMMON' },
    { id: 'LONG_TENDRIL', title: 'Long Tendril', description: '+10% tendril range.', unit: 'units', current: 400, next: 440, stacks: 0, rarity: 'COMMON' });
  rare.splice(0, 3,
    { id: 'FAST_METABOLISM', title: 'Fast Metabolism', description: 'Insatiable reaches its maximum bonus 10% sooner.', unit: 's', current: 10, next: 9, stacks: 0, rarity: 'RARE' },
    { id: 'FALLEN_ALLIES', title: 'Fallen Allies', description: '+15% tendril damage per currently fallen ally; excludes self, spectators and departed players.', unit: '%/ally', current: 15, next: 30, stacks: 1, rarity: 'RARE' },
    { id: 'VITAL_SURGE', title: 'Vital Surge', description: '+20 percentage points to maximum Life Force weapon bonus.', unit: '%', current: 100, next: 120, stacks: 0, rarity: 'RARE' });
}
if (query.has('colony')) {
  rare.splice(0, 3,
    { id: 'VIRULENT_SPORES', title: 'Virulent Spores', description: "+10% spore drain per second, based on the enemy's current HP. Maximum 10 cards.", unit: '% current HP/s', current: 4, next: 4.4, stacks: 0, rarity: 'RARE' },
    { id: 'PERSISTENT_COLONY', title: 'Persistent Colony', description: 'Spore infection lasts 1 second longer. Repeat hits refresh the full duration. Maximum 10 cards.', unit: 's', current: 5, next: 6, stacks: 0, rarity: 'RARE' },
    { id: 'SPRAWLING_COLONY', title: 'Sprawling Colony', description: '+10% Overgrowth spread radius. Maximum 10 cards.', unit: 'units', current: 400, next: 440, stacks: 0, rarity: 'RARE' });
}
if (query.has('arc')) {
  common.splice(0, 3,
    { id: 'HEAVY_CALIBER', title: 'Heavy Caliber', description: '+10% lightning damage per second.', unit: 'HP/s', current: 3, next: 3.3, stacks: 0, rarity: 'COMMON' },
    { id: 'ARC_WIDTH', title: 'Conductive Channel', description: '+10% lightning hit width; does not increase DPS.', unit: 'units', current: 6, next: 6.6, stacks: 0, rarity: 'COMMON' },
    { id: 'ARC_REACH', title: 'Long Arc', description: '+10% lightning jump radius.', unit: 'units', current: 500, next: 550, stacks: 0, rarity: 'COMMON' });
  rare.splice(0, 3,
    { id: 'ARC_POWER', title: 'Arc Resonance', description: '+15% lightning damage per second. Maximum 10 cards.', unit: '%', current: 0, next: 15, stacks: 0, rarity: 'RARE' },
    { id: 'RETURN_POWER', title: 'Closed Circuit', description: '+10 percentage points of return impulse damage, up to 100%.', unit: '%', current: 50, next: 60, stacks: 0, rarity: 'RARE' },
    { id: 'HIGH_VOLTAGE', title: 'High Voltage', description: '+0.15 to the full-charge weapon damage multiplier.', unit: '×', current: 2, next: 2.15, stacks: 0, rarity: 'RARE' });
}
if (query.has('static')) rare.splice(0, 3,
  { id: 'STATIC_POWER', title: 'Static Potential', description: '+5 dash pulse damage. Maximum 10 cards.', unit: 'HP', current: 0, next: 5, stacks: 0, rarity: 'RARE' },
  { id: 'WIDE_SPARK', title: 'Wide Spark', description: '+10% passive and Blink discharge radius.', unit: 'units', current: 200, next: 220, stacks: 0, rarity: 'RARE' },
  { id: 'LIVE_WIRE', title: 'Live Wire', description: '+20 discharge damage.', unit: 'HP', current: 0, next: 20, stacks: 0, rarity: 'RARE' });
if (queenAbility === 'LOCKED_IN') rare.splice(0, 3,
  { id: 'KEEN_ANTENNAE', title: 'Keen Antennae', description: '+10% companion shot guidance range. Maximum 4 cards.', unit: 'units', current: 720, next: 792, stacks: 0, rarity: 'RARE' },
  { id: 'WATCH_VOLLEY', title: 'Watch Volley', description: '+15% automatic companion fire rate. Maximum 3 cards.', unit: 'shots/s', current: 2, next: 2.3, stacks: 0, rarity: 'RARE' },
  { id: 'SELECT_BROOD', title: 'Select Brood', description: "+12% companion damage; does not increase the owner's shot damage.", unit: '×', current: .5, next: .56, stacks: 0, rarity: 'RARE' });
if (queenAbility === 'LAST_STAND') rare.splice(0, 3,
  { id: 'TIGHT_FORMATION', title: 'Tight Formation', description: '+0.5 percentage points of damage reduction per companion. Maximum 3 cards.', unit: '%/companion', current: 10, next: 10.5, stacks: 0, rarity: 'RARE' },
  { id: 'LAST_BULWARK', title: 'Last Bulwark', description: '+0.25 seconds of Last Stand invulnerability. Maximum 4 cards.', unit: 's', current: 1, next: 1.25, stacks: 0, rarity: 'RARE' },
  { id: 'BIG_FAMILY', title: 'Big Family', description: '+1 maximum companion.', unit: 'companions', current: 3, next: 4, stacks: 0, rarity: 'RARE' });
const progress: Progression = { stacks: {}, stats: {}, classes: {}, common, rare: query.has('commonOnly') ? [] : rare,
  commonPick: '', rarePick: '', ready: false, inertiaSeconds: 1.5, afterburnSpeedPercent: 60, overloadMaxSeconds: 8,
  mistSeconds: 6, freezeSeconds: 5, healingReceivedPercent: 100, pickupRadius: 42,
  afterburnSeconds: 4, mistRadius: 155, frostSeconds: 1, frostDamagePercent: 0, fallenDamagePercent: 0 };
const volt = query.has('arc') || query.has('static');
const kind = queenAbility ? 'QUEEN' : volt ? 'VOLT' : 'CRYO';
const ability = queenAbility ?? (query.has('arc') ? 'RETURN_CURRENT' : query.has('static') ? 'BREAKDOWN' : 'FROST');
const room: Room = { code: 'PREVIEW', host: 1, state: 'PLAYING', epoch: 1, elapsed: 90, wave: 2, choosingUpgrades: true,
  mode: 'WAVES', selectedBoss: 'TIMUR', encounter: 'TIMUR', settings: structuredClone(defaultSettings), bossMaxHp: 5000,
  brunoMaxHp: 150, matchResults: [], players: Array.from({ length: 8 }, (_, i) => ({ id: i + 1,
    name: ['Local player', 'Wingmate', 'Electric fly', 'Broodmother', 'Cryofly', 'Ace Fly', 'Symbiote', 'Last survivor'][i],
    class: kind, ability, inRound: true, upgrades: { ...progress, ready: i > 0 && i < 6 } })) };
if (query.has('selected')) { room.players[0].upgrades = { ...progress, commonPick: common[1].id, rarePick: rare[0].id, ready: true }; }
useGame.setState({ room, id: query.has('spectator') ? 99 : 1, connected: true });
world.bossX = world.previousBossX = CENTER_X; world.bossY = world.previousBossY = CENTER_Y; world.bossHp = 0;
world.actors = [{ id: 1, x: CENTER_X + 400, y: CENTER_Y, angle: -Math.PI / 2, hp: 10, seq: 0, tongueHitTick: -100,
  stamina: 200, dashUntil: 0, invulnerableUntil: 0, dashX: 0, dashY: 0, forcedUntil: 0, forcedVx: 0, forcedVy: 0, kit: { ...idleKit(), kind: queenAbility ? 1 : volt ? 3 : 2 } }];
world.previous = world.actors;

// Extra rows are layout-only clones, not new gameplay categories or offers.
if (query.get('rows') === '4') {
  const observer = new MutationObserver(() => {
    const rows = document.querySelector('.upgrade-rows');
    if (!rows || rows.children.length !== 2) return;
    observer.disconnect();
    for (let i = 0; i < 2; i++) {
      const row = rows.children[i].cloneNode(true) as HTMLElement;
      row.setAttribute('aria-label', `Layout preview row ${i + 3}`);
      row.querySelector('h2')!.firstChild!.textContent = `Future row ${i + 3}`;
      row.querySelectorAll('button').forEach(button => { button.tabIndex = -1; button.style.pointerEvents = 'none'; });
      rows.appendChild(row);
    }
  });
  observer.observe(document.getElementById('root')!, { childList: true, subtree: true });
}
// Simulate server acknowledgements so independent row selection can be inspected without a server.
document.addEventListener('click', event => {
  const button = (event.target as Element).closest<HTMLButtonElement>('.upgrade-card');
  if (!button || button.disabled) return;
  const card = [...common, ...rare].find(card => button.textContent?.includes(t(card.title)));
  if (!card) return;
  queueMicrotask(() => {
    const next = structuredClone(useGame.getState().room!);
    const p = next.players[0].upgrades!;
    if (card.rarity === 'COMMON') p.commonPick = card.id; else p.rarePick = card.id;
    p.ready = !!p.commonPick && (!p.rare.length || !!p.rarePick);
    useGame.setState({ room: next });
  });
}, true);
createRoot(document.getElementById('root')!).render(<div className="app app--match"><main className="match"><div className="arena-frame">
  <Arena inputBlocked/><UpgradeChoices onSurrender={() => { document.querySelector('.upgrade-heading strong')!.textContent = 'Surrender requested (preview)'; }}/>
</div></main></div>);
