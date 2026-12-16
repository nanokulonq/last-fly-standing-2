import { Application } from 'pixi.js';
import { movement } from './protocol.mjs';
import { send, useGame } from './store';
import { useDefense, type DefenseRoom, type Point, type Tower } from './defense';
import { DefenseView, PAD } from './DefenseView';

type Controls = { blocked: boolean; selected: Tower | null; focus: number };
const clamp = (n: number, min: number, max: number) => Math.max(min, Math.min(n, max));

function freeCell(room: DefenseRoom, team: number, point: Point) {
  const { columns, width, height, cells } = room.rules;
  const x = point.x - team % columns * width, y = point.y - Math.floor(team / columns) * height;
  const cell = cells.findIndex(c => Math.abs(x - c.x) <= PAD / 2 && Math.abs(y - c.y) <= PAD / 2);
  return room.areas[team]?.towers.some(b => b.cell === cell) ? -1 : cell;
}

export function mountDefense(host: HTMLDivElement, id: number, controls: Controls, select: (tower: Tower | null) => void) {
  const app = new Application(), keys = new Set<string>();
  const initial = useDefense.getState().room!;
  const { width, height, columns } = initial.rules;
  const team = initial.players.find(p => p.id === id)!.team;
  const first = team >= 0 ? team : Math.max(0, initial.areas.findIndex(a => a.hp > 0));
  const center = (i: number) => ({ x: (i % columns + .5) * width, y: (Math.floor(i / columns) + .5) * height });
  const camera = center(first);
  let pointer: Point | null = null, target: Point | null = null;
  let left = 0, top = 0, scale = 1, vx = 0, vy = 0, sequence = 0;
  let initialized = false, disposed = false, moving = false;
  function playable(room: DefenseRoom) {
    return !controls.blocked && room.state === 'PLAYING' && room.areas[team]?.hp > 0;
  }
  function transmit() {
    const room = useDefense.getState().room;
    if (!room || room.epoch !== initial.epoch || room.state !== 'PLAYING') return;
    if (!playable(room)) keys.clear();
    const { dx, dy } = movement(keys);
    if (!moving && !dx && !dy) return;
    moving = !!(dx || dy);
    send({ type: 'input', epoch: room.epoch, seq: ++sequence, dx, dy });
  }
  function reset() {
    pointer = target = null;
    keys.clear(); vx = vy = 0;
    transmit();
  }
  function keydown(event: KeyboardEvent) {
    const room = useDefense.getState().room;
    if (!room || !playable(room) || event.ctrlKey || event.metaKey || event.altKey) return;
    if (event.code === 'Escape') select(null);
    if (event.code === 'KeyQ' && !event.repeat) {
      const tower = room.rules.towers[0];
      if (room.players.find(p => p.id === id)!.gold >= tower.cost) select(tower);
      else useGame.setState({ error: 'Not enough gold.' });
    }
    if (!['KeyW', 'KeyA', 'KeyS', 'KeyD', 'ArrowUp', 'ArrowLeft', 'ArrowRight', 'ArrowDown'].includes(event.code)) return;
    event.preventDefault();
    if (!event.repeat) { keys.add(event.code); transmit(); }
  }
  function keyup(event: KeyboardEvent) { if (keys.delete(event.code)) transmit(); }
  function move(event: PointerEvent) { pointer = { x: event.clientX, y: event.clientY }; }
  function leave() { pointer = null; }
  function world(p: Point) { return { x: left + p.x / scale, y: top + p.y / scale }; }
  function down(event: PointerEvent) {
    const room = useDefense.getState().room;
    if (event.button === 2) { select(null); return; }
    if (event.button !== 0 || !room || !playable(room) || !controls.selected) return;
    const cell = freeCell(room, team, world({ x: event.clientX, y: event.clientY }));
    if (cell < 0) return;
    send({ type: 'build', epoch: room.epoch, team, cell, tower: controls.selected.id });
    select(null);
  }

  async function init() {
    await app.init({ resizeTo: host, background: '#0c1d1b', antialias: true, preference: 'webgl' });
    if (disposed) { app.destroy(true, { children: true }); return; }
    initialized = true;
    host.appendChild(app.canvas);
    const view = new DefenseView(initial);
    app.stage.addChild(view.root);
    app.canvas.addEventListener('pointerdown', down);
    app.ticker.add(clock => {
      const room = useDefense.getState().room;
      if (!room || disposed) return;
      const dt = Math.min(.05, clock.deltaMS / 1000), ease = 1 - Math.exp(-12 * dt);
      const screen = app.screen;
      scale = Math.min(screen.width / width, screen.height / height);
      const w = screen.width / scale, h = screen.height / scale;
      if (controls.blocked) reset();
      if (controls.focus >= 0) {
        target = center(controls.focus); controls.focus = -1;
        vx = vy = 0; pointer = null;
      }
      const edge = (v: number, size: number) => clamp((v - size + 30) / 26, 0, 1) - clamp((30 - v) / 26, 0, 1);
      const dx = pointer ? edge(pointer.x, screen.width) : 0, dy = pointer ? edge(pointer.y, screen.height) : 0;
      if (dx || dy) target = null;
      if (target) {
        camera.x += (target.x - camera.x) * ease;
        camera.y += (target.y - camera.y) * ease;
      } else {
        vx += (dx * 1250 - vx) * ease; vy += (dy * 1250 - vy) * ease;
        camera.x += vx * dt; camera.y += vy * dt;
      }
      // Keep every corridor reachable, including when a portrait screen is taller than the map.
      camera.x = clamp(camera.x, width / 2, columns * width - width / 2);
      camera.y = clamp(camera.y, height / 2, Math.ceil(room.areas.length / columns) * height - height / 2);
      left = camera.x - w / 2; top = camera.y - h / 2;
      view.root.scale.set(scale);
      view.root.position.set(-left * scale, -top * scale);
      const selected = playable(room) ? controls.selected : null;
      const hover = selected && pointer ? freeCell(room, team, world(pointer)) : -1;
      app.canvas.style.cursor = selected ? hover >= 0 ? 'pointer' : 'crosshair' : 'default';
      view.draw(room, id, left, top, w, h, selected, hover);
    });
  }

  void init().catch(error => {
    if (!disposed) useGame.setState({ error: `WebGL could not start: ${error.message}` });
  });
  const timer = setInterval(transmit, 1000 / 30);
  window.addEventListener('blur', reset);
  window.addEventListener('keydown', keydown);
  window.addEventListener('keyup', keyup);
  window.addEventListener('pointermove', move);
  document.documentElement.addEventListener('pointerleave', leave);
  return () => {
    disposed = true;
    clearInterval(timer);
    window.removeEventListener('blur', reset);
    window.removeEventListener('keydown', keydown);
    window.removeEventListener('keyup', keyup);
    window.removeEventListener('pointermove', move);
    document.documentElement.removeEventListener('pointerleave', leave);
    if (initialized) {
      app.canvas.removeEventListener('pointerdown', down);
      app.destroy(true, { children: true });
    }
  };
}
