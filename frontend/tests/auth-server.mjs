// Run an isolated real JAR against the test-only OIDC provider, never Telegram.
import { spawn } from 'node:child_process';
import { copyFile, mkdir } from 'node:fs/promises';
import net from 'node:net';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { DatabaseSync } from 'node:sqlite';
import { startProvider } from './oidc-provider.mjs';
const root = fileURLToPath(new URL('../../', import.meta.url));
const reservation = net.createServer();
await new Promise(resolve => reservation.listen(0, '127.0.0.1', resolve));
const port = reservation.address().port;
await new Promise(resolve => reservation.close(resolve));
const base = `http://127.0.0.1:${port}`;
const home = path.join(root, '.tools', `auth-fixture-${Date.now()}`); await mkdir(home, { recursive: true });
// The server imports waves relative to its working directory; keep suites independent of the live rotation.
await mkdir(path.join(home, 'content/td'), { recursive: true });
await copyFile(path.join(root, 'frontend/tests/fixtures/td-waves.json'), path.join(home, 'content/td/waves.json'));
const provider = await startProvider(base, { setRole(id, role) {
  // Fixture-only SQL mirrors manual role assignment; production has no role mutation endpoint.
  const db = new DatabaseSync(path.join(home, 'data/game.sqlite'));
  try { db.exec('PRAGMA busy_timeout=5000'); db.prepare('UPDATE users SET role=? WHERE id=?').run(role, id); }
  finally { db.close(); }
} });
const java = process.env.JAVA_HOME ? path.join(process.env.JAVA_HOME, 'bin', process.platform === 'win32' ? 'java.exe' : 'java') : 'java';
const app = spawn(java, ['-jar', path.join(root, 'backend/build/libs/backend.jar')], {
  cwd: home, stdio: 'inherit', env: { ...process.env, PORT: String(port), GAME_PUBLIC_URL: base,
    GAME_PROJECT_ROOT: home, TELEGRAM_CLIENT_ID: 'fixture-client', TELEGRAM_CLIENT_SECRET: 'fixture-secret',
    GAME_TELEGRAM_ISSUER: provider.issuer,
  },
});
let stopping = false;
async function stop() { if (stopping) return; stopping = true; app.kill(); await provider.close(); }
provider.server.on('fixture-shutdown', () => { void stop(); });
process.on('SIGINT', () => { void stop(); }); process.on('SIGTERM', () => { void stop(); });
app.on('exit', code => { void provider.close(); process.exitCode = stopping ? 0 : code || 1; });
for (let i = 0; i < 120; i++) {
  if (app.exitCode !== null) throw new Error('Fixture application exited before startup');
  try { if ((await fetch(`${base}/api/health`)).ok) break; } catch { /* Await startup. */ }
  if (i === 119) { await stop(); throw new Error('Fixture startup timed out'); }
  await new Promise(resolve => setTimeout(resolve, 500));
}
console.log(`AUTH_FIXTURE_READY ${JSON.stringify({ base, provider: provider.issuer, pid: app.pid, data: home })}`);
