// Runs WebSocket suites in parallel, each worker on its own isolated fixture server with a faster simulation clock.
// Usage: node tests/run-integration.mjs [suite...] [--scale=4] [--jobs=5] [--repeat=1]
import { spawn } from 'node:child_process';
import { once } from 'node:events';
import { existsSync } from 'node:fs';
import { mkdir, readdir, rm, writeFile } from 'node:fs/promises';
import { availableParallelism } from 'node:os';
import path from 'node:path';
import readline from 'node:readline';
import { fileURLToPath } from 'node:url';
import { parseArgs } from 'node:util';

const tests = fileURLToPath(new URL('./', import.meta.url)), root = path.resolve(tests, '../..');
const { values, positionals } = parseArgs({ allowPositionals: true, options: {
  scale: { type: 'string', default: '4' }, jobs: { type: 'string' }, repeat: { type: 'string', default: '1' } } });
const positive = (name, value) => {
  if (!/^[1-9]\d*$/.test(value)) throw new Error(`--${name} must be a positive integer`);
  return Number(value);
};
const scale = positive('scale', values.scale), repeat = positive('repeat', values.repeat);
// Longest suites start first so that one of them does not run alone at the end.
const slowest = ['tower-defense', 'integration', 'boss-battle', 'classes', 'vlad', 'kirill'];
const label = file => file === 'integration.mjs' ? 'integration' : file.replace(/-integration\.mjs$/, '');
const available = (await readdir(tests)).filter(f => f === 'integration.mjs' || f.endsWith('-integration.mjs'))
  .filter(f => f !== path.basename(fileURLToPath(import.meta.url))).map(label);
const requested = positionals.map(name => label(path.basename(name)));
const unknown = requested.filter(name => !available.includes(name));
if (unknown.length) throw new Error(`Unknown suites: ${unknown.join(', ')}. Available: ${available.join(', ')}`);
const rank = name => slowest.includes(name) ? slowest.indexOf(name) : slowest.length;
const suites = (requested.length ? requested : available).sort((a, b) => rank(a) - rank(b));
const queue = suites.flatMap(name => Array.from({ length: repeat }, (_, i) => ({ name, run: i + 1 })));
const jobs = Math.min(queue.length, values.jobs ? positive('jobs', values.jobs) : Math.max(1, Math.min(5, Math.floor(availableParallelism() / 2))));
if (!existsSync(path.join(root, 'backend/build/libs/backend.jar'))) throw new Error('Build the frontend and backend JAR first.');

const logs = path.join(root, 'test-results/integration');
await mkdir(logs, { recursive: true });
const fixtures = new Set(), failures = [];
const seconds = from => `${((performance.now() - from) / 1000).toFixed(1)}s`;

async function startFixture() {
  const child = spawn(process.execPath, ['--experimental-sqlite', path.join(tests, 'auth-server.mjs')],
    { cwd: root, stdio: ['ignore', 'pipe', 'pipe'], env: { ...process.env, GAME_TEST_TIME_SCALE: String(scale) } });
  const fixture = { child, exit: once(child, 'exit'), output: '' };
  fixtures.add(fixture);
  child.stderr.on('data', data => { fixture.output += data; });
  for await (const line of readline.createInterface({ input: child.stdout })) {
    if (line.startsWith('AUTH_FIXTURE_READY ')) { Object.assign(fixture, JSON.parse(line.slice(19))); break; }
    fixture.output += `${line}\n`;
  }
  if (!fixture.base) { fixtures.delete(fixture); throw new Error(`Fixture did not start:\n${fixture.output.slice(-3000)}`); }
  child.stdout.resume();
  return fixture;
}
async function stopFixture(fixture) {
  if (!fixtures.delete(fixture)) return;
  if (fixture.provider) await fetch(new URL('/fixture/shutdown', fixture.provider), { method: 'POST' }).catch(() => fixture.child.kill());
  else fixture.child.kill();
  await fixture.exit;
}
async function runSuite({ name, run }, fixture) {
  const from = performance.now(), title = repeat > 1 ? `${name} #${run}` : name;
  const file = name === 'integration' ? 'integration.mjs' : `${name}-integration.mjs`;
  const child = spawn(process.execPath, ['--experimental-sqlite', '--no-warnings', path.join(tests, file)],
    { cwd: path.join(root, 'frontend'), stdio: ['ignore', 'pipe', 'pipe'], timeout: 300_000,
      env: { ...process.env, GAME_URL: fixture.base, GAME_TEST_AUTH_URL: fixture.provider, GAME_TEST_DATA: fixture.data, GAME_TEST_TIME_SCALE: String(scale) } });
  let output = '';
  for (const stream of [child.stdout, child.stderr]) stream.on('data', data => { output += data; });
  const [code] = await once(child, 'close');
  const log = path.join(logs, `${name}${repeat > 1 ? `-${run}` : ''}.log`);
  await writeFile(log, output);
  console.log(`${code === 0 ? 'PASS' : 'FAIL'} ${title} ${seconds(from)}`);
  if (code !== 0) { failures.push(title); console.log(`${output.slice(-2500)}\nFull log: ${path.relative(root, log)}`); }
}
async function worker() {
  const fixture = await startFixture();
  try { for (let task; (task = queue.shift());) await runSuite(task, fixture); }
  finally { await stopFixture(fixture); }
  if (!failures.length && path.basename(fixture.data).startsWith('auth-fixture-')) await rm(fixture.data, { recursive: true, force: true, maxRetries: 5 });
}
for (const signal of ['SIGINT', 'SIGTERM']) process.once(signal, async () => {
  queue.length = 0;
  await Promise.all([...fixtures].map(stopFixture));
  process.exit(130);
});
const from = performance.now(), total = queue.length;
console.log(`${total} suite runs, ${jobs} servers, simulation clock x${scale}`);
const workers = await Promise.allSettled(Array.from({ length: jobs }, worker));
for (const { reason } of workers) if (reason) { failures.push('fixture'); console.error(reason.message); }
console.log(failures.length ? `Failed: ${failures.join(', ')} (${seconds(from)})` : `All ${total} suite runs passed in ${seconds(from)}`);
process.exitCode = failures.length ? 1 : 0;
