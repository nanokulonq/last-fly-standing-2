import { CENTER_X, CENTER_Y } from './arenaGeometry.mjs';
import type { Settings } from './generated/settings.mjs';
export type { Settings } from './generated/settings.mjs';
import { create } from 'zustand';
import { notifyAchievements } from './metaNotices';
import { leaveConnection } from './leaveConnection.mjs';
import { receiveChat, receiveDefense, receiveFrame, useBalance, useDefense, useFishing } from './defense';
import { refreshAuth } from './auth';
import { receiveGameSounds, resetGameSounds } from './gameSounds';
import { BRUNO_Y, BrunoPhase, FightPhase, decodeFrame, idleFrost, idleKit, idlePickups, idleQueen, idleSymbiote, idleTimurAttacks } from './protocol.mjs';

import type { Progression } from './progression';
export type ClassName = 'ACE' | 'QUEEN' | 'CRYO' | 'VOLT' | 'SYMBIOTE';
export type Encounter = 'TIMUR' | 'KIRILL' | 'MENTOR' | 'VLAD';
export type MatchResult = { id: number; name: string; damage: number; survivalSeconds: number };
export type MusicState = { track: string; serial: number; position: number; loop?: boolean; receivedAt?: number };
export type Room = { music?: MusicState | null; code: string; host: number; state: 'LOBBY' | 'PLAYING' | 'VICTORY' | 'DEFEAT'; epoch: number; elapsed: number; wave: number; startCountdown?: number; choosingUpgrades?: boolean; mode: 'WAVES' | 'BOSS'; selectedBoss: Encounter; matchResults: MatchResult[]; bossMaxHp: number; brunoMaxHp: number; settings: Settings; encounter: Encounter; players: { id: number; name: string; inRound: boolean; class: ClassName; upgrades?: Progression; ability?: string }[] };
export type Actor = ReturnType<typeof decodeFrame>['actors'][number];
export type Tongue = { phase: number; time: number; target: number; attackId: number; strikeX: number; strikeY: number; tipX: number; tipY: number };
const idleTongue = (): Tongue => ({ phase: 0, time: 0, target: 0, attackId: 0, strikeX: CENTER_X + 1.2, strikeY: CENTER_Y - 26.4, tipX: CENTER_X + 1.2, tipY: CENTER_Y - 26.4 });
export type Shot = { id: number; team: number; x: number; y: number; vx: number; vy: number; tick: number; owner: number; born: number; kind: number };
export type Impact = { id: number; x: number; y: number; angle: number; damage: number; tick: number; boss: number; kind: number };
export type BrunoState = ReturnType<typeof decodeFrame>['bruno'];
const idleBruno = (): BrunoState => ({ phase: BrunoPhase.dormant, time: 0, x: CENTER_X, y: BRUNO_Y, hp: 0, target: 0, leftAngle: Math.PI / 2, rightAngle: Math.PI / 2, strikeX: CENTER_X, strikeY: CENTER_Y, locked: false });
export type Arrow = { id: number; mode: number; tick: number; speed: number; vx: number; vy: number; points: number[]; previous?: Arrow };
export const arrowState = new Map<number, Arrow>();
type TurnstileSample = ReturnType<typeof decodeFrame>['turnstiles'][number];
export type Turnstile = TurnstileSample & { previous?: TurnstileSample };
export const turnstileState = new Map<number, Turnstile>();
type KirillFrame = NonNullable<ReturnType<typeof decodeFrame>['kirill']>;
export type VladFrame = NonNullable<ReturnType<typeof decodeFrame>['vlad']>;
export const vladKeys = new Map<number, VladFrame['keys']['flights'][number]>();
export const vladKisses = new Map<number, VladFrame['kisses']['flights'][number]>();
export const vladCombines = new Map<number, VladFrame['combines']['flights'][number]>();
export type MentorFrame = NonNullable<ReturnType<typeof decodeFrame>['mentor']>;
export type MentorFlight = MentorFrame['flights'][number] & { previous?: MentorFrame['flights'][number] };
export const mentorPlanes = new Map<number, MentorFlight>();
export const mentorFlights = new Map<number, MentorFlight>();
export const mentorMoney: MentorFrame['money'] = [];
export type KirillState = Omit<KirillFrame, 'flights' | 'removed' | 'effects'>;
export type KirillFlightSample = KirillFrame['flights'][number];
export type KirillEffectSample = KirillFrame['effects'][number];
export const kirillFlights = new Map<number, KirillFlightSample>();
export const kirillEffects: KirillEffectSample[] = [];
// Bounded presentation queue: preserves spawn-and-hit events between render frames.
export type VoltEffect = ReturnType<typeof decodeFrame>['volt']['effects'][number];
export type PlayerHit = ReturnType<typeof decodeFrame>['playerHits'][number];
export type SymbioteHeal = ReturnType<typeof decodeFrame>['symbiote']['heals'][number];
export const combatEvents = { shots: [] as Shot[], impacts: [] as Impact[], playerHits: [] as PlayerHit[], volt: [] as VoltEffect[], heals: [] as SymbioteHeal[] };
export const world = { epoch: 0, tick: 0, motionTick: 0, received: 0, actors: [] as Actor[], previous: [] as Actor[], shots: new Map<number, Shot>(), bossX: CENTER_X, bossY: CENTER_Y, bossAngle: 0, previousBossX: CENTER_X, previousBossY: CENTER_Y, previousDimaX: 0, previousDimaY: 0, previousCar: null as KirillState['car'] | null, previousBossAngle: 0, bossHp: 0, elapsed: 0, tickMs: 0, playerBullets: 0, bossBullets: 0, tongue: idleTongue(), previousTongue: idleTongue(), timurAttacks: idleTimurAttacks(), previousTimurAttacks: idleTimurAttacks(), mouthOpenUntil: -1, swallowedTick: -100, arrowCount: 0, bruno: idleBruno(), previousBruno: idleBruno(), pickups: idlePickups(), queen: idleQueen(), symbiote: idleSymbiote(), arc: [] as ReturnType<typeof decodeFrame>['arc'], aceMarks: [] as ReturnType<typeof decodeFrame>['aceMarks'], aceEchoes: [] as ReturnType<typeof decodeFrame>['aceEchoes'], aceDiscs: [] as ReturnType<typeof decodeFrame>['aceDiscs'], cryo: [] as ReturnType<typeof decodeFrame>['cryo'], parasites: [] as ReturnType<typeof decodeFrame>['parasites'], volt: { primaryStunUntil: 0, brunoStunUntil: 0 }, frost: { timur: idleFrost(), bruno: idleFrost() }, fightPhase: Number(FightPhase.opening), fightTime: 0, kickTime: -1, kickLeft: false, turnstileCount: 0, kirill: null as KirillState | null, previousVlad: null as VladFrame | null, vlad: null as VladFrame | null, mentor: null as MentorFrame | null };
export const metrics = { fps: 0, frameMs: 0, incoming: 0, outgoing: 0, inRate: 0, outRate: 0 };
function clearHazards() {
  world.timurAttacks = idleTimurAttacks(); world.previousTimurAttacks = idleTimurAttacks();
  world.previousVlad = null; world.vlad = null; vladKeys.clear(); vladCombines.clear(); vladKisses.clear();
  world.mentor = null; mentorFlights.clear(); mentorPlanes.clear(); mentorMoney.length = 0;
  world.pickups = idlePickups(); arrowState.clear(); turnstileState.clear();
  world.mouthOpenUntil = -1; world.swallowedTick = -100; world.arrowCount = world.turnstileCount = 0;
  world.kickTime = -1; world.kickLeft = false;
  world.kirill = null; world.previousCar = null; kirillFlights.clear(); kirillEffects.length = 0;
}
function clearFight() { world.fightPhase = FightPhase.opening; world.fightTime = 0; }
function clearBruno() { world.bruno = idleBruno(); world.previousBruno = idleBruno(); world.frost = { timur: idleFrost(), bruno: idleFrost() }; }
function clearClasses() {
  world.queen = idleQueen(); world.symbiote = idleSymbiote(); world.cryo = []; world.arc = []; world.aceMarks = []; world.aceEchoes = []; world.aceDiscs = []; world.parasites = [];
  world.volt = { primaryStunUntil: 0, brunoStunUntil: 0 };
  world.frost = { timur: idleFrost(), bruno: idleFrost() };
  for (const actor of [...world.actors, ...world.previous]) actor.kit = { ...idleKit(), kind: actor.kit.kind };
}
type Store = { id: number; room: Room | null; error: string; connecting: boolean; connected: boolean; canEditSettings: boolean; ping: number; revision: number; debug: boolean };
export const useGame = create<Store>(() => ({ id: 0, room: null, error: '', connecting: false, connected: false, canEditSettings: false, ping: 0, revision: 0, debug: false }));
function musicSample(sample: MusicState | null | undefined, latency = 0): MusicState | null {
  return sample ? { ...sample, position: sample.position + latency / 1000, receivedAt: performance.now() } : null;
}
function receiveMusic(sample: MusicState | null | undefined, latency = 0) {
  const room = useGame.getState().room;
  const defense = useDefense.getState().room;
  const music = musicSample(sample, latency);
  if (room?.state === 'PLAYING') useGame.setState({ room: { ...room, music } });
  else if (defense?.state === 'PLAYING') useDefense.setState({ room: { ...defense, music } });
}
let socket: WebSocket | null = null;
let heartbeat: ReturnType<typeof setInterval> | undefined;
export function send(message: object) {
  if (socket?.readyState !== WebSocket.OPEN) return;
  const text = JSON.stringify(message); socket.send(text); metrics.outgoing += new TextEncoder().encode(text).length;
}
export async function connect(code?: string, game: 'CLASSIC' | 'TOWER_DEFENSE' = 'CLASSIC') {
  if (useGame.getState().connecting || useGame.getState().connected) return;
  useGame.setState({ connecting: true, error: '' });
  try {
    const user = await refreshAuth();
    if (!user?.username) { useGame.setState({ connecting: false, error: 'Please sign in.' }); return; }
  } catch { useGame.setState({ connecting: false, error: 'Could not load your profile. Please try again.' }); return; }
  if (!useGame.getState().connecting) return;
  const url = new URL('/ws', location.href); url.protocol = location.protocol === 'https:' ? 'wss:' : 'ws:';
  const ws = new WebSocket(url); socket = ws; ws.binaryType = 'arraybuffer';
  let expectsSnapshot = false, snapshotTick = -1, snapshotMotionTick = -1;
  ws.onopen = () => {
    useGame.setState({ connected: true, connecting: false });
    send(code ? { type: 'join', code, binaryVersion: 2 } : { type: 'create', game, binaryVersion: 2 });
    heartbeat = setInterval(() => {
      send({ type: 'ping', time: performance.now() }); metrics.inRate = metrics.incoming / 2; metrics.outRate = metrics.outgoing / 2;
      metrics.incoming = metrics.outgoing = 0;
    }, 2000);
  };
  ws.onmessage = event => {
    if (socket !== ws) return;
    if (event.data instanceof ArrayBuffer) {
      metrics.incoming += event.data.byteLength;
      let frame: ReturnType<typeof decodeFrame>;
      try { frame = decodeFrame(event.data); }
      catch {
        disconnect(false);
        useGame.setState({ error: 'Unsupported or invalid game data. Reload to update the client.' });
        return;
      }
      if (frame.epoch !== useGame.getState().room?.epoch) return;
      if (frame.tick <= world.tick) return;
      const previousTick = world.tick;
      const firstFrame = world.tick < 0;
      if (expectsSnapshot) { snapshotTick = frame.tick; snapshotMotionTick = frame.motionTick; expectsSnapshot = false; }
      world.previous = firstFrame ? frame.actors : world.actors;
      world.previousTimurAttacks = firstFrame ? frame.timurAttacks : world.timurAttacks;
      world.previousTongue = firstFrame ? frame.tongue : world.tongue;
      world.previousBruno = firstFrame ? frame.bruno : world.bruno;
      world.previousBossX = firstFrame ? frame.bossX : world.bossX;
      world.previousBossY = firstFrame ? frame.bossY : world.bossY;
      world.previousBossAngle = firstFrame ? frame.bossAngle : world.bossAngle;
      const { arrows, removedArrows, turnstiles, removedTurnstiles, kirill, mentor, vlad, volt, ...snapshot } = frame;
      Object.assign(world, { ...snapshot, volt: { primaryStunUntil: volt.primaryStunUntil, brunoStunUntil: volt.brunoStunUntil }, received: performance.now() });
      for (const effect of volt.effects) if (effect.tick > snapshotTick && combatEvents.volt.length < 128) combatEvents.volt.push(effect);
      for (const heal of frame.symbiote.heals) if (heal.tick > snapshotTick && combatEvents.heals.length < 128) combatEvents.heals.push(heal);
      for (const update of arrows) {
        const old = arrowState.get(update.id);
        // Retain one sample only; never chain past snapshots across a long fight.
        if (old) old.previous = undefined;
        arrowState.set(update.id, { ...update, previous: old });
      }
      for (const id of removedArrows) arrowState.delete(id);
      for (const update of turnstiles) {
        const old = turnstileState.get(update.id);
        if (old) old.previous = undefined;
        turnstileState.set(update.id, { ...update, previous: old });
      }
      for (const id of removedTurnstiles) turnstileState.delete(id);
      if (kirill) {
        const { flights, removed, effects, ...state } = kirill;
        // Dima interpolates between frames like the primary boss so his walk cycle sees continuous motion.
        const previous = firstFrame ? null : world.kirill;
        world.previousDimaX = previous?.dimaX ?? state.dimaX;
        world.previousDimaY = previous?.dimaY ?? state.dimaY;
        world.previousCar = previous?.car ?? state.car;
        world.kirill = state;
        for (const flight of flights) kirillFlights.set(flight.id, flight);
        for (const id of removed) kirillFlights.delete(id);
        for (const effect of effects) if (effect.tick > snapshotMotionTick && kirillEffects.length < 128) kirillEffects.push(effect);
      } else {
        world.kirill = null; world.previousCar = null; kirillFlights.clear(); kirillEffects.length = 0;
      }
      world.previousVlad = world.vlad; world.vlad = vlad;
      if (vlad) {
        for (const f of vlad.kisses.flights) vladKisses.set(f.id, f);
        for (const id of vlad.kisses.removed) vladKisses.delete(id);
        for (const f of vlad.keys.flights) vladKeys.set(f.id, f);
        for (const id of vlad.keys.removed) vladKeys.delete(id);
        for (const f of vlad.combines.flights) vladCombines.set(f.id, f);
        for (const id of vlad.combines.removed) vladCombines.delete(id);
      } else { vladKeys.clear(); vladCombines.clear(); vladKisses.clear(); }
      world.mentor = mentor;
      if (mentor) {
        for (const f of mentor.planes.flights) mentorPlanes.set(f.id, f);
        for (const id of mentor.planes.removed) mentorPlanes.delete(id);
        for (const f of mentor.flights) {
          const previous = mentorFlights.get(f.id); if (previous) previous.previous = undefined;
          mentorFlights.set(f.id, { ...f, previous });
        }
        for (const id of mentor.removed) mentorFlights.delete(id);
        for (const m of mentor.money) if (m.tick > snapshotMotionTick && mentorMoney.length < 128) mentorMoney.push(m);
      } else { mentorFlights.clear(); mentorPlanes.clear(); mentorMoney.length = 0; }
      if (frame.state !== 1) clearHazards();
      for (const shot of frame.spawned) world.shots.set(shot.id, shot);
      for (const id of frame.removed) world.shots.delete(id);
      for (const shot of frame.spawned)
        if (!shot.team && shot.born > Math.max(snapshotTick, previousTick) && combatEvents.shots.length < 2048) combatEvents.shots.push(shot);
      for (const hit of frame.impacts)
        if (hit.tick > snapshotTick && combatEvents.impacts.length < 2048) combatEvents.impacts.push(hit);
      for (const hit of frame.playerHits)
        if (hit.tick > snapshotTick && combatEvents.playerHits.length < 256) combatEvents.playerHits.push(hit);
      receiveGameSounds(frame, useGame.getState().id, snapshotTick, useGame.getState().room!.encounter);
      useGame.setState(s => ({ revision: s.revision + 1 })); return;
    }
    metrics.incoming += new TextEncoder().encode(event.data).length;
    const message = JSON.parse(event.data);
    if (message.type === 'achievements' && Array.isArray(message.completed)) notifyAchievements(message.completed);
    if (message.type === 'welcome') {
      expectsSnapshot = message.snapshot === true;
      useGame.setState({ id: message.id, canEditSettings: message.canEditSettings === true });
    }
    if (message.type === 'error') {
      useGame.setState({ error: message.message });
      if (useFishing.getState().pending) useFishing.setState({ pending: false });
      if (!useGame.getState().room && !useDefense.getState().room) disconnect(false);
    }
    if (message.type === 'pong') {
      const roundTrip = Math.max(0, performance.now() - message.time);
      useGame.setState({ ping: Math.round(roundTrip) });
      if ('music' in message) receiveMusic(message.music, Math.min(roundTrip / 2, 1000));
    }
    if (message.type === 'music') receiveMusic(message.music);
    if (message.type === 'defense') receiveFrame(message);
    if (message.type === 'chat') receiveChat(message);
    if (message.type === 'fishing' && message.epoch === useDefense.getState().room?.epoch)
      useFishing.setState({ offer: message, received: performance.now(), result: null, pending: false });
    if (message.type === 'fishingResult' && message.attempt === useFishing.getState().offer?.attempt)
      useFishing.setState({ result: message, pending: false });
    if (message.type === 'defenseSettings') {
      if (message.failed) useBalance.setState({ pending: false, failed: true });
      else useBalance.setState({ saved: message.settings, pending: false, failed: false });
    }
    if (message.type === 'room') message.music = musicSample(message.music);
    if (message.type === 'room' && message.game === 'TOWER_DEFENSE') {
      if (useDefense.getState().room?.code !== message.code) history.replaceState(null, '', `/?room=${message.code}`);
      receiveDefense(message);
      return;
    }
    if (message.type === 'room') {
      const previousRoom = useGame.getState().room;
      if (previousRoom?.code !== message.code || world.epoch !== message.epoch || message.state === 'LOBBY') {
        resetGameSounds(message.state === 'PLAYING');
        snapshotTick = snapshotMotionTick = -1;
        world.shots.clear(); clearHazards(); clearFight(); world.actors = []; world.previous = []; world.tick = -1; world.elapsed = 0; world.bossHp = message.bossMaxHp; world.epoch = message.epoch;
        combatEvents.shots.length = combatEvents.impacts.length = combatEvents.playerHits.length = combatEvents.volt.length = combatEvents.heals.length = 0;
        world.bossX = world.previousBossX = CENTER_X; world.bossY = world.previousBossY = CENTER_Y; world.bossAngle = world.previousBossAngle = 0;
        world.tongue = idleTongue(); world.previousTongue = idleTongue(); clearBruno(); world.motionTick = 0;
      }
      if (message.state !== 'PLAYING') { resetGameSounds(false); world.shots.clear(); clearHazards(); clearBruno(); clearClasses(); world.tongue = idleTongue(); world.previousTongue = idleTongue(); }
      useGame.setState({ room: message });
      history.replaceState(null, '', `/?room=${message.code}`);
    }
  };
  ws.onerror = () => useGame.setState({ error: 'Could not reach the server. Check your connection and try again.' });
  ws.onclose = () => {
    if (socket !== ws) return;
    resetGameSounds(false);
    clearInterval(heartbeat); socket = null; clearHazards(); clearFight(); clearBruno(); clearClasses();
    combatEvents.shots.length = combatEvents.impacts.length = combatEvents.playerHits.length = combatEvents.volt.length = combatEvents.heals.length = 0;
    useGame.setState(s => ({ connecting: false, connected: false, canEditSettings: false, error: s.room || useDefense.getState().room ? 'Connection lost. Use the invite link to rejoin.' : s.error || 'Connection closed. Please try again.' }));
    void refreshAuth().then(user => { if (!user) useGame.setState({ error: 'Session expired. Please sign in again.' }); }).catch(() => {});
  };
}
export function disconnect(reset = true) {
  receiveDefense(null);
  resetGameSounds(false);
  clearInterval(heartbeat); const old = socket; socket = null; leaveConnection(old); world.shots.clear(); clearHazards(); clearFight(); clearBruno(); clearClasses();
  combatEvents.shots.length = combatEvents.impacts.length = combatEvents.playerHits.length = combatEvents.volt.length = combatEvents.heals.length = 0;
  world.tongue = idleTongue(); world.previousTongue = idleTongue();
  useGame.setState({ connected: false, connecting: false, canEditSettings: false, room: null, id: 0, ...(reset ? { error: '' } : {}) });
  if (reset) history.replaceState(null, '', '/');
}
