import assert from 'node:assert/strict';
import { Client } from './client.mjs';
import { DefenseCamera } from '../src/defenseCamera.mjs';
import { DefenseMovement } from '../src/defenseMovement.mjs';

const clients = [];
async function open() {
  const c = await new Client({ role: 'user' }).open();
  clients.push(c);
  return c;
}
async function join(host) {
  const c = await open();
  c.send({ type: 'join', code: host.room.code });
  await c.wait(v => v.room);
  return c;
}
async function rejected(client, command) {
  const from = client.messages.length;
  client.send(command);
  await client.wait(c => c.messages.slice(from).some(m => m.type === 'error'));
}

try {
  const host = await open();
  host.send({ type: 'create', game: 'TOWER_DEFENSE' });
  await host.wait(c => c.room?.game === 'TOWER_DEFENSE');
  const guest = await join(host);
  guest.send({ type: 'team', team: 5 });
  await host.wait(c => c.room.players[1]?.team === 5);
  await rejected(guest, { type: 'shuffle' });
  await rejected(guest, { type: 'start' });
  await rejected(host, { type: 'class', class: 'CRYO' });
  await rejected(host, { type: 'skin', skin: 42 });
  host.send({ type: 'skin', skin: 2 });
  guest.send({ type: 'skin', skin: 2 });
  await guest.wait(c => c.room.players.every(p => p.skin === 2));
  host.send({ type: 'start' });
  await host.wait(c => c.room.state === 'PLAYING');
  const epoch = host.room.epoch;
  const { cells, paths } = host.room.rules;
  assert.equal(cells.length, 288);
  assert.equal(paths.length, 2);
  const [path, right] = paths;
  const cell = cells.findIndex(p => Math.hypot(p.x - path[0].x, p.y - path[0].y) < 360);
  const build = { type: 'build', tower: 'BASIC', team: 0, cell, epoch };
  host.send(build);
  const rightCell = cells.findIndex(p => Math.hypot(p.x - right[0].x, p.y - right[0].y) < 360);
  guest.send({ ...build, team: 5, cell: rightCell });
  await guest.wait(c => c.room.players.every(p => p.gold === 900));
  await rejected(host, { ...build, cell: .1 });
  await rejected(guest, { ...build, cell: 1 });
  const spectator = await join(host);
  assert.deepEqual(spectator.room.players.map(p => p.skin), [2, 2, 0]);
  await rejected(host, { type: 'skin', skin: 3 });
  await rejected(spectator, { type: 'skin', skin: 1 });
  assert.equal(spectator.room.players.at(-1).team, -1);
  assert.equal(spectator.room.frame.actors.length, 2);
  assert.equal(spectator.room.areas[5].towers.length, 1);
  await rejected(spectator, { ...build, cell: 2 });
  await rejected(spectator, { type: 'team', team: 1 });
  await rejected(host, { type: 'shuffle' });
  const camera = new DefenseCamera(host.room.rules, host.room.areas.length, 0);
  camera.update({ width: 1600, height: 900 }, .016);
  const movement = new DefenseMovement(camera, 0, epoch, order => host.send(order));
  const startX = host.room.frame.actors[0].x;
  movement.press(1, { x: 320, y: 480 }, 0);
  await spectator.wait(c => c.messages.some(m => m.type === 'defense' && m.actors[0].x < startX));
  const target = { x: (1200 - camera.left) * camera.scale, y: (600 - camera.top) * camera.scale };
  movement.update(target, 100);
  movement.release(target);
  await spectator.wait(c => c.messages.some(m => m.type === 'defense' && Math.abs(m.actors[0].x - 1200) < .01 && Math.abs(m.actors[0].y - 600) < .01));
  await spectator.wait(c => c.messages.some(m => m.type === 'defense' && m.shots.length));
  const { shots } = spectator.messages.find(m => m.type === 'defense' && m.shots.length);
  assert.deepEqual(shots.map(s => [s.team, s.cell, s.route, s.x]),
    [[0, cell, 0, path[0].x], [5, rightCell, 1, right[0].x]]);
  assert.ok(shots.every(s => s.y > path[0].y));
  assert.equal(spectator.room.frame.enemies[0].y, path[0].y);
  assert.deepEqual(spectator.room.frame.enemies.map(e => [e.team, e.route, e.x]),
    [[0, 0, path[0].x], [0, 1, right[0].x], [5, 0, path[0].x], [5, 1, right[0].x]]);
  assert.equal(host.frames, 0);
  await host.close();
  await guest.wait(c => c.room.host === guest.id);
  guest.send({ type: 'surrender' });
  await spectator.wait(c => c.room.state === 'DEFEAT');
  spectator.send({ type: 'skin', skin: 3 });
  await guest.wait(c => c.room.players[1].skin === 3);
  guest.send({ type: 'start' });
  await spectator.wait(c => c.room.epoch > epoch);
  assert.equal(spectator.room.frame.actors.length, 2);
  assert.equal(spectator.room.players[1].team, 0);
  assert.equal(spectator.room.players[1].skin, 3);
  assert.ok(spectator.room.areas.every(a => !a.towers.length));
  guest.send({ type: 'surrender' });
  guest.send({ type: 'lobby' });
  await guest.wait(c => c.room.state === 'LOBBY');
  for (let size = 3; size <= 12; size++) {
    await join(guest);
    if (size !== 6 && size !== 7) continue;
    await guest.wait(c => c.room.players.length === size);
    const before = guest.room;
    guest.send({ type: 'shuffle' });
    await guest.wait(c => c.room !== before);
    await spectator.wait(c => JSON.stringify(c.room.players) === JSON.stringify(guest.room.players));
    const teams = spectator.room.players.map(p => p.team).sort();
    assert.deepEqual(teams, Array.from({ length: size }, (_, i) => Math.floor(i / 2)));
  }
  await guest.wait(c => c.room.players.length === 12);
  await rejected(await open(), { type: 'join', code: guest.room.code });
  guest.send({ type: 'start' });
  await spectator.wait(c => c.room.frame.actors.length === 12);
  assert.equal(spectator.room.areas.filter(a => a.hp > 0).length, 6);
  console.log('Tower Defense room, shuffle, movement, construction, spectating, host migration, restart and capacity passed');
} finally {
  await Promise.all(clients.map(c => c.close()));
}
