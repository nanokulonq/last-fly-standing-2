import { talentSpot, priceFor, towerRange } from './defenseTalents';
import { Application } from 'pixi.js';
import { DefenseCamera } from './defenseCamera.mjs';
import { DefenseMovement } from './defenseMovement.mjs';
import { send, useGame } from './store';
import { catalog, missingElement, overlapsThermal, purchaseKeys, categories, elements, fishingSpot, shopSpot, itemKeys, isMercenary, isOrb, defenseWorld, elementalOf, levelsFor, type ItemAim, useDefense, isInspection, type Choice, type DefenseRoom, type Placement, type Point } from './defense';
import { roadSpot } from './defenseRoad.mjs';
import { DefenseView } from './DefenseView';
import { loadDefenseArt, PAD } from './DefenseArt';

type Controls = { talents: () => void; skill: () => void; hunting: boolean; hasSkill: boolean; seen: boolean; free: boolean; blocked: boolean; aim: ItemAim | null; choice: Choice; focus: number; action: (key: 'Q' | 'E' | 'T') => void; fish: () => void; shop: () => void; useSlot: (slot: number) => void; setAim: (aim: ItemAim) => void };

function cellAt(room: DefenseRoom, { x, y }: Point) {
  return room.rules.cells.findIndex(c => Math.abs(x - c.x) <= PAD / 2 && Math.abs(y - c.y) <= PAD / 2);
}

function wallButton(room: DefenseRoom, { x, y }: Point) {
  const tree = talentSpot(room.rules);
  if (Math.hypot(x - tree.x, y - tree.y) <= tree.radius) return 'talents';
  const spot = shopSpot(room.rules);
  if (Math.hypot(x - spot.x, y - spot.y) <= spot.radius) return 'shop';
  const fish = fishingSpot(room.rules);
  return Math.hypot(x - fish.x, y - fish.y) <= fish.radius ? 'fish' : null;
}

function freeCell(room: DefenseRoom, team: number, point: Point) {
  const cell = cellAt(room, point);
  return room.areas[team]?.towers.some(b => b.cell === cell) ? -1 : cell;
}

// Keep one object per selection, so the view redraws free cells only when it changes.
let moving: { key: string; tower: Placement } | null = null;
function placement(room: DefenseRoom, team: number, from: NonNullable<ItemAim['from']>) {
  const building = room.areas[team].towers.find(b => b.cell === from.cell && b.level === from.level);
  if (!building) return null;
  const key = [room.epoch, building.type, towerRange(room, building.owner, 100), building.owner, from.cell, from.level].join();
  if (moving?.key !== key) {
    const tower = room.rules.towers.find(t => t.id === building.type)!;
    moving = { key, tower: { ...tower, range: towerRange(room, building.owner, levelsFor(room.rules.balance, tower)[from.level - 1].range), from: from.cell } };
  }
  return moving.tower;
}

function itemTarget(room: DefenseRoom, id: number, team: number, aim: ItemAim, point: Point) {
  const { width, height, paths, balance, cells } = room.rules;
  const { x, y } = point;
  let valid = x >= 0 && x <= width && y >= 0 && y <= height;
  const { item } = aim;
  if (isOrb(item)) {
    const distance = (door: Point) => Math.hypot(door.x - x, door.y - y);
    const door = paths[1] && distance(paths[1][0]) < distance(paths[0][0]) ? paths[1][0] : paths[0][0];
    return { point, valid, center: door, radius: 116, cell: -1, level: 0 };
  }
  if (item === 'BAIT') return { point, valid, center: point, radius: balance.talents.baitRadius, cell: -1, level: 0 };
  if (item === 'STELE') {
    const spot = roadSpot(paths, point);
    const crowded = spot && (room.areas[team].walls?.some(w => Math.hypot(w.x - spot.x, w.y - spot.y) < 245)
      || defenseWorld.current?.enemies.some(e => e.team === team && e.unit !== 'DRONE'
        && spot.points.some((p: Point) => Math.hypot(e.x - p.x, e.y - p.y) < 100)));
    return { point, valid: valid && !!spot?.valid && !crowded, center: spot ?? point, radius: 70, cell: -1, level: 0 };
  }
  if (item === 'HONEY' || item === 'TORPEDO' || item === 'GEYSERBEAM') {
    const radius = balance.items[item === 'HONEY' ? 'honeyRadius' : item === 'TORPEDO' ? 'torpedoRadius' : 'geyserbeamRadius'];
    return { point, valid, center: point, radius, cell: -1, level: 0 };
  }
  const cell = cellAt(room, point);
  if (aim.from) {
    const moved = placement(room, team, aim.from);
    valid = !!moved && cell >= 0 && freeCell(room, team, point) >= 0
      && !(moved.dual === 'THERMAL' && overlapsThermal(room, team, cell, moved.range, moved.from));
    return { point, valid, center: cells[cell] ?? point, radius: PAD * .65, cell, level: 0 };
  }
  const target = room.areas[team].towers.find(b => b.cell === cell);
  valid = !!target && target.owner === id && (item === 'ORDER' ? target.level < 4 : item !== 'INJECTION' || target.type !== 'MINT');
  if (valid && target?.type === 'THERMAL' && item === 'ORDER') {
    const tower = room.rules.towers.find(t => t.id === target.type)!;
    valid = !overlapsThermal(room, team, cell, towerRange(room, id, levelsFor(balance, tower)[target.level].range));
  }
  return { point, valid, center: cells[cell] ?? point, radius: PAD * .65, cell, level: target?.level ?? 0 };
}

export function mountDefense(host: HTMLDivElement, id: number, controls: Controls, select: (choice: Choice) => void) {
  const app = new Application();
  const initial = useDefense.getState().room!;
  const team = initial.players.find(p => p.id === id)!.team;
  const first = team >= 0 ? team : Math.max(0, initial.areas.findIndex(a => a.hp > 0));
  const camera = new DefenseCamera(initial.rules, initial.areas.length, first);
  const movement = new DefenseMovement(camera, team, initial.epoch, send);
  let pointer: Point | null = null, captured: number | null = null;
  let initialized = false, disposed = false;
  function playable(room: DefenseRoom) {
    return !controls.blocked && room.state === 'PLAYING' && room.areas[team]?.hp > 0;
  }
  function reset() {
    pointer = null;
    movement.cancel();
    camera.reset();
    if (captured !== null && app.canvas.hasPointerCapture(captured)) app.canvas.releasePointerCapture(captured);
    captured = null;
  }
  function hunt(point: Point) {
    const room = useDefense.getState().room!;
    let target = -1, best = Infinity, center = point;
    for (const e of defenseWorld.current?.enemies ?? []) {
      if (e.team !== team || e.ghostUntil || e.unit === 'EGG' || e.phased || e.hp <= 0) continue;
      const d = Math.hypot(e.x - point.x, e.y - point.y);
      if (d < best && d <= (e.general || elementalOf(room, e) ? 140 : 80)) {
        best = d;
        center = e;
        target = e.id;
      }
    }
    return { point, center, valid: target >= 0, target, radius: 65 };
  }
  function keydown(event: KeyboardEvent) {
    const room = useDefense.getState().room;
    if (!room || event.defaultPrevented || controls.blocked || event.ctrlKey || event.metaKey || event.altKey) return;
    if (event.code === 'Escape') { select(null); return; }
    if (!playable(room)) return;
    if (event.code === 'Tab') {
      event.preventDefault();
      if (!event.repeat) { select(null); controls.talents(); }
      return;
    }
    if (!controls.choice && !controls.aim && controls.hasSkill && event.code === 'KeyQ' && !event.shiftKey) {
      if (!event.repeat) controls.skill();
      return;
    }
    const slot = itemKeys.findIndex(key => event.code === (/\d/.test(key) ? 'Digit' : 'Key') + key);
    if (slot >= 0 && !event.repeat) controls.useSlot(slot);
    if (controls.aim) return;
    if (isInspection(controls.choice) && (event.code === 'KeyQ' || event.code === 'KeyE' || event.code === 'KeyT')) {
      if (!event.repeat) controls.action(event.code === 'KeyQ' ? 'Q' : event.code === 'KeyE' ? 'E' : 'T');
      return;
    }
    const index = purchaseKeys.findIndex(key => event.code === 'Key' + key);
    if (typeof controls.choice === 'string' && index >= 0) {
      const tower = catalog(room.rules.towers, controls.choice)[index];
      const me = room.players.find(p => p.id === id)!;
      if (!event.repeat && tower && (controls.free || me.gold >= priceFor(room.rules.balance.talents, me, tower)) && !missingElement(tower, me.unlocked)) select(tower);
      return;
    }
    const category = categories.find(e => event.code === 'Key' + elements[e].key);
    if (category && !event.repeat && room.players.find(p => p.id === id)?.unlocked.includes(category)) {
      movement.cancel();
      select(controls.choice === category ? null : category);
    }
  }
  function move(event: PointerEvent) {
    if (event.pointerId === movement.pointerId && !(event.buttons & 2)) movement.cancel();
    if (event.pointerId === captured) {
      if (!(event.buttons & 4) || controls.blocked) { reset(); return; }
      camera.pan(event.clientX, event.clientY);
    }
    pointer = { x: event.clientX, y: event.clientY };
  }
  function release(event: PointerEvent) {
    if (event.pointerId === captured) reset();
    if (event.pointerId !== movement.pointerId) return;
    const room = useDefense.getState().room;
    if (event.type === 'pointerup' && event.button === 2 && room && playable(room) && controls.choice === null && !controls.aim)
      movement.release({ x: event.clientX, y: event.clientY });
    else movement.cancel();
  }
  function leave() { pointer = null; movement.cancel(); }
  function wheel(event: WheelEvent) {
    event.preventDefault();
    if (controls.blocked || captured !== null) return;
    const unit = event.deltaMode === WheelEvent.DOM_DELTA_LINE ? 32 :
      event.deltaMode === WheelEvent.DOM_DELTA_PAGE ? app.screen.height : 1;
    pointer = { x: event.clientX, y: event.clientY };
    camera.wheel(event.deltaY * unit, pointer.x, pointer.y);
  }
  function down(event: PointerEvent) {
    const room = useDefense.getState().room;
    if (!room || room.epoch !== initial.epoch || controls.blocked) return;
    if (event.button === 1) {
      movement.cancel();
      event.preventDefault(); // Suppress browser autoscroll.
      app.canvas.setPointerCapture(event.pointerId);
      captured = event.pointerId;
      camera.grab(event.clientX, event.clientY);
      return;
    }
    if (captured !== null || room.state !== 'PLAYING') return;
    pointer = { x: event.clientX, y: event.clientY };
    const choice = controls.choice;
    const active = playable(room);
    if (active && controls.hunting) {
      if (event.button === 2) select(null);
      if (event.button !== 0) return;
      const { valid, target } = hunt(camera.local(team, pointer));
      if (valid) {
        send({ type: 'talent', action: 'activate', epoch: room.epoch, target });
        select(null);
      }
      return;
    }
    if (active && controls.aim) {
      if (event.button === 2) { select(null); return; }
      if (event.button !== 0 || controls.aim.item === 'HANDS' || isMercenary(controls.aim.item)) return;
      const { slot, item } = controls.aim;
      const point = camera.local(team, pointer);
      const { valid, cell, level, center } = itemTarget(room, id, team, controls.aim, point);
      if (!valid) return;
      if (item === 'WRENCH' && !controls.aim.from) {
        controls.setAim({ slot, item, from: { cell, level } });
        return;
      }
      const base = { epoch: room.epoch, slot, x: point.x, y: point.y };
      if (item === 'STELE') { base.x = center.x; base.y = center.y; }
      send(isOrb(item) ? { type: 'useOrb', ...base, element: item } : { type: 'useItem', ...base, item, team, cell, level,
        ...controls.aim.from && { ...controls.aim.from, to: cell } });
      select(null);
      return;
    }
    if (event.button === 2) {
      if (!active) { select(null); return; }
      if (isInspection(choice) && choice.team === team) {
        const tower = room.areas[team].towers.find(b => b.cell === choice.cell);
        if (tower?.owner === id && tower.direction !== undefined) {
          const point = camera.local(team, pointer), origin = room.rules.cells[tower.cell];
          const dx = point.x - origin.x, dy = point.y - origin.y;
          if (dx || dy) send({ type: 'aimTower', epoch: room.epoch, team, cell: tower.cell, direction: Math.atan2(dy, dx) });
          return;
        }
      }
      if (controls.choice !== null) { select(null); return; }
      movement.press(event.pointerId, pointer, performance.now());
      return;
    }
    if (event.button !== 0) return;
    const area = active ? team : camera.teamAt(pointer);
    if (!room.areas[area]) { select(null); return; }
    const local = camera.local(area, pointer);
    const button = active && wallButton(room, local);
    if (button) {
      select(null);
      controls[button]();
      return;
    }
    const cell = cellAt(room, local);
    const built = room.areas[area].towers.some(b => b.cell === cell);
    if (built || !active || !choice || typeof choice !== 'object' || isInspection(choice)) {
      const same = isInspection(choice) && choice.team === area && choice.cell === cell;
      select(built && !same ? { team: area, cell } : null);
      return;
    }
    if (cell < 0 || choice.dual === 'THERMAL' && overlapsThermal(room, team, cell, choice.range)) return;
    send({ type: 'build', epoch: room.epoch, team, cell, tower: choice.id, free: controls.free });
    select(null);
  }

  async function init() {
    const art = await loadDefenseArt();
    if (disposed) return;
    await app.init({ resizeTo: host, background: '#080c0b', antialias: true, preference: 'webgl' });
    if (disposed) { app.destroy(true, { children: true }); return; }
    initialized = true;
    host.appendChild(app.canvas);
    const view = new DefenseView(initial, art);
    app.stage.addChild(view.root);
    app.canvas.addEventListener('wheel', wheel, { passive: false });
    app.canvas.addEventListener('pointerdown', down);
    app.canvas.addEventListener('pointermove', move);
    app.canvas.addEventListener('pointerleave', leave);
    app.canvas.addEventListener('pointerup', release);
    app.canvas.addEventListener('pointercancel', release);
    app.canvas.addEventListener('lostpointercapture', release);
    app.ticker.add(clock => {
      const room = useDefense.getState().room;
      if (!room || disposed) return;
      const screen = app.screen;
      if (controls.blocked) reset();
      else if (controls.focus >= 0) {
        reset();
        camera.focus = camera.teamCenter(controls.focus);
        controls.focus = -1;
      }
      camera.update(screen, Math.min(.05, clock.deltaMS / 1000));
      if (!playable(room) || controls.hunting || controls.aim || controls.choice !== null) movement.cancel();
      else if (movement.pointerId !== null) movement.update(pointer, performance.now());
      const { left, top, scale } = camera;
      view.root.scale.set(scale);
      view.root.position.set(-left * scale, -top * scale);
      const selected = !playable(room) ? null : controls.aim?.from ? placement(room, team, controls.aim.from)
        : typeof controls.choice === 'object' && !isInspection(controls.choice) ? controls.choice : null;
      const hover = selected && pointer && captured === null ? freeCell(room, team, camera.local(team, pointer)) : -1;
      const button = playable(room) && pointer && captured === null && wallButton(room, camera.local(team, pointer));
      const target = controls.hunting && pointer && playable(room) ? hunt(camera.local(team, pointer))
        : controls.aim && pointer && playable(room) && controls.aim.item !== 'HANDS' && !isMercenary(controls.aim.item)
        ? itemTarget(room, id, team, controls.aim, camera.local(team, pointer)) : null;
      app.canvas.style.cursor = captured !== null ? 'grabbing' : target ? target.valid ? 'crosshair' : 'not-allowed' : button || selected && hover >= 0 ? 'pointer' : selected ? 'crosshair' : 'default';
      const inspected = isInspection(controls.choice) ? controls.choice : null;
      view.draw(room, id, left, top, screen.width / scale, screen.height / scale, selected, hover, clock.deltaMS / 1000, inspected, target, controls.seen);
    });
  }

  void init().catch(error => {
    if (!disposed) useGame.setState({ error: `WebGL could not start: ${error.message}` });
  });
  window.addEventListener('blur', reset);
  window.addEventListener('keydown', keydown);
  return () => {
    disposed = true;
    reset();
    window.removeEventListener('blur', reset);
    window.removeEventListener('keydown', keydown);
    if (initialized) {
      app.canvas.removeEventListener('wheel', wheel);
      app.canvas.removeEventListener('pointerdown', down);
      app.canvas.removeEventListener('pointermove', move);
      app.canvas.removeEventListener('pointerleave', leave);
      app.canvas.removeEventListener('pointerup', release);
      app.canvas.removeEventListener('pointercancel', release);
      app.canvas.removeEventListener('lostpointercapture', release);
      app.destroy(true, { children: true });
    }
  };
}
