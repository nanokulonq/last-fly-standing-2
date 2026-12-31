// Run an isolated real JAR against the test-only OIDC provider, never Telegram.
import { spawn } from 'node:child_process';
import { existsSync } from 'node:fs';
import { copyFile, mkdir, readdir } from 'node:fs/promises';
import net from 'node:net';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { DatabaseSync } from 'node:sqlite';
import { startProvider } from './oidc-provider.mjs';
const root = fileURLToPath(new URL('../../', import.meta.url));
const home = path.join(root, '.tools', `auth-fixture-${Date.now()}-${process.pid}`); await mkdir(home, { recursive: true });
// The server imports waves relative to its working directory; keep suites independent of the live rotation.
await mkdir(path.join(home, 'content/td'), { recursive: true });
await copyFile(path.join(root, 'frontend/tests/fixtures/td-waves.json'), path.join(home, 'content/td/waves.json'));
// Prefer the project JDK from setup.ps1: a system JAVA_HOME may be too old for the JAR.
const executable = process.platform === 'win32' ? 'java.exe' : 'java';
const local = (await readdir(path.join(root, '.tools'))).filter(name => name.startsWith('jdk-25'))
  .map(name => path.join(root, '.tools', name)).find(dir => existsSync(path.join(dir, 'bin', executable)));
const jdk = local ?? process.env.JAVA_HOME;
const java = jdk ? path.join(jdk, 'bin', executable) : 'java';
async function freePort() {
  const reservation = net.createServer();
  await new Promise(resolve => reservation.listen(0, '127.0.0.1', resolve));
  const { port } = reservation.address();
  await new Promise(resolve => reservation.close(resolve));
  return port;
}
function setRole(id, role) {
  // Fixture-only SQL mirrors manual role assignment; production has no role mutation endpoint.
  const db = new DatabaseSync(path.join(home, 'data/game.sqlite'));
  try { db.exec('PRAGMA busy_timeout=5000'); db.prepare('UPDATE users SET role=? WHERE id=?').run(role, id); }
  finally { db.close(); }
}
let app, provider, stopping = false;
async function stop() { if (stopping) return; stopping = true; app?.kill(); await provider?.close(); }
process.on('SIGINT', () => { void stop(); }); process.on('SIGTERM', () => { void stop(); });

/** Resolves once this very process listens; a health request could be answered by a fixture that took the same port. */
async function start() {
  const port = await freePort(), base = `http://127.0.0.1:${port}`;
  provider = await startProvider(base, { setRole });
  provider.server.on('fixture-shutdown', () => { void stop(); });
  app = spawn(java, ['-jar', path.join(root, 'backend/build/libs/backend.jar')], {
    cwd: home, stdio: ['inherit', 'pipe', 'inherit'], env: { ...process.env, PORT: String(port), SERVER_ADDRESS: '127.0.0.1', GAME_PUBLIC_URL: base,
      GAME_PROJECT_ROOT: home, TELEGRAM_CLIENT_ID: 'fixture-client', TELEGRAM_CLIENT_SECRET: 'fixture-secret',
      GAME_TELEGRAM_ISSUER: provider.issuer, TELEGRAM_BOT_TOKEN: '',
    },
  });
  let output = '';
  const outcome = await new Promise(resolve => {
    const timer = setTimeout(() => resolve('timeout'), 60_000), settle = value => { clearTimeout(timer); resolve(value); };
    app.stdout.on('data', data => {
      process.stdout.write(data);
      if (output.length < 100_000) output += data;
      if (output.includes(`Netty started on port ${port}`)) settle('ready');
    });
    app.once('exit', () => settle('exit'));
    app.once('error', () => settle('exit'));
  });
  if (outcome === 'ready' && (await fetch(`${base}/api/health`)).ok) return base;
  app.kill(); await provider.close();
  if (outcome === 'exit' && !stopping && /already in use/.test(output)) return null;
  throw new Error(outcome === 'timeout' ? 'Fixture startup timed out' : 'Fixture application exited before startup');
}
// Another process can take the port between its reservation and the application start.
let base = null;
for (let attempt = 0; attempt < 5 && !base; attempt++) base = await start();
if (!base) throw new Error('Could not find a free port for the fixture');
app.on('exit', code => { void provider.close(); process.exitCode = stopping ? 0 : code || 1; });
console.log(`AUTH_FIXTURE_READY ${JSON.stringify({ base, provider: provider.issuer, pid: app.pid, data: home })}`);
