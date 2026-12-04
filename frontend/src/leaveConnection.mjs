/** Release membership before the WebSocket close handshake; bound stalled transport cleanup. */
export function leaveConnection(socket) {
  if (!socket) return;
  if (socket.readyState !== 1) { socket.close(); return; }
  const cleanup = () => {
    clearTimeout(timeout);
    socket.removeEventListener('message', received);
    socket.removeEventListener('close', cleanup);
  };
  const finish = () => { cleanup(); socket.close(); };
  const received = event => {
    if (typeof event.data !== 'string') return;
    try { if (JSON.parse(event.data).type === 'left') finish(); } catch { /* Await acknowledgement or deadline. */ }
  };
  const timeout = setTimeout(finish, 1000);
  socket.addEventListener('message', received);
  socket.addEventListener('close', cleanup, { once: true });
  try { socket.send(JSON.stringify({ type: 'leave' })); } catch { finish(); }
}
