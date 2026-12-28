import assert from 'node:assert/strict';
import test from 'node:test';
import { roadSpot } from '../src/defenseRoad.mjs';

const left = [{ x: 500, y: 0 }, { x: 500, y: 1000 }, { x: 1000, y: 1000 }, { x: 1000, y: 0 }];
const paths = [left, left.map(p => ({ x: 2100 - p.x, y: p.y }))];

test('a stele snaps to one road and to the middle of the shared corridor', () => {
  const side = roadSpot(paths, { x: 560, y: 500 });
  assert.deepEqual([side.x, side.y, side.points.length, side.valid], [500, 500, 1, true]);
  const center = roadSpot(paths, { x: 1080, y: 600 });
  assert.deepEqual([center.x, center.y, center.points.length, center.valid], [1050, 600, 2, true]);
  // Sending the snapped point back selects the same spot.
  assert.deepEqual(roadSpot(paths, center), center);
});

test('a stele rejects open ground, entrances and the exit', () => {
  assert.equal(roadSpot(paths, { x: 750, y: 500 }), null);
  assert.equal(roadSpot(paths, { x: 500, y: 60 }).valid, false);
  assert.equal(roadSpot(paths, { x: 1000, y: 200 }).valid, false);
});
