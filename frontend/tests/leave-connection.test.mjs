import { test } from 'node:test';
import assert from 'node:assert/strict';
import { leaveConnection } from '../src/leaveConnection.mjs';

class Socket extends EventTarget {
  readyState = 1; sent = []; closes = 0;
  send(value) { this.sent.push(JSON.parse(value)); }
  close() { this.closes++; this.readyState = 3; this.dispatchEvent(new Event('close')); }
  message(data) { this.dispatchEvent(new MessageEvent('message', { data })); }
}
test('leaving requests membership removal and waits for acknowledgement before closing', t => {
  t.mock.timers.enable({ apis: ['setTimeout'] });
  const socket = new Socket(); leaveConnection(socket);
  assert.deepEqual(socket.sent, [{ type: 'leave' }]); assert.equal(socket.closes, 0);
  socket.message('{"type":"room"}'); socket.message(new ArrayBuffer(4)); assert.equal(socket.closes, 0);
  socket.message('{"type":"left"}'); assert.equal(socket.closes, 1);
  t.mock.timers.tick(1000); assert.equal(socket.closes, 1);
});
test('stalled and already-closing sockets have bounded, idempotent cleanup', t => {
  t.mock.timers.enable({ apis: ['setTimeout'] });
  const stalled = new Socket(); leaveConnection(stalled); t.mock.timers.tick(1000); assert.equal(stalled.closes, 1);
  const closed = new Socket(); closed.readyState = 2; leaveConnection(closed); assert.equal(closed.closes, 1); assert.deepEqual(closed.sent, []);
  const dropped = new Socket(); leaveConnection(dropped); dropped.close(); t.mock.timers.tick(1000); assert.equal(dropped.closes, 1);
});
