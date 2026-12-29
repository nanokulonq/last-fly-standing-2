// Test-only OIDC provider. No fixture routes or alternate login exist in the game JAR.
import http from 'node:http';
import { createHash, generateKeyPairSync, randomBytes, sign } from 'node:crypto';
import { gzipSync } from 'node:zlib';
const random = () => randomBytes(16).toString('hex');
export async function startProvider(base, { setRole } = {}) {
  const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
  const jwk = { ...publicKey.export({ format: 'jwk' }), kid: 'fixture-key', alg: 'RS256', use: 'sig' };
  const codes = new Map();
  let issuer;
  const server = http.createServer(async (req, res) => {
    const url = new URL(req.url, issuer);
    function json(body, status = 200) { res.writeHead(status, { 'Content-Type': 'application/json' }); res.end(JSON.stringify(body)); }
    try {
      if (url.pathname === '/.well-known/jwks.json') {
        // Telegram can send gzip even when the request omits Accept-Encoding.
        res.writeHead(200, { 'Content-Type': 'application/json', 'Content-Encoding': 'gzip' });
        return res.end(gzipSync(JSON.stringify({ keys: [jwk] })));
      }
      if (url.pathname === '/auth') {
        const code = random();
        codes.set(code, { params: url.searchParams, expires: Date.now() + 60000 });
        const target = new URL(url.searchParams.get('redirect_uri'));
        target.searchParams.set('code', code); target.searchParams.set('state', url.searchParams.get('state'));
        res.writeHead(302, { Location: target.href }); return res.end();
      }
      if (url.pathname === '/token' && req.method === 'POST') {
        const chunks = []; for await (const chunk of req) chunks.push(chunk);
        const body = new URLSearchParams(Buffer.concat(chunks).toString());
        const code = codes.get(body.get('code')); codes.delete(body.get('code'));
        if (!code || code.expires < Date.now() || req.headers.authorization !== `Basic ${Buffer.from('fixture-client:fixture-secret').toString('base64')}`
          || body.get('redirect_uri') !== code.params.get('redirect_uri') || body.get('client_id') !== 'fixture-client'
          || createHash('sha256').update(body.get('code_verifier') ?? '').digest('base64url') !== code.params.get('code_challenge')) return json({ error: 'invalid_grant' }, 400);
        const now = Math.floor(Date.now() / 1000), fault = code.params.get('fixture_fault');
        const claims = { iss: issuer, sub: code.params.get('fixture_subject') ?? 'browser-user', aud: 'fixture-client', iat: now, exp: now + 300, nonce: code.params.get('nonce') };
        if (fault === 'issuer') claims.iss = 'https://wrong.example';
        if (fault === 'audience') claims.aud = 'wrong-client';
        if (fault === 'expiry') claims.exp = now - 120;
        if (fault === 'nonce') claims.nonce = 'wrong-nonce';
        if (fault === 'subject') claims.sub = 123;
        const encoded = [Buffer.from(JSON.stringify({ alg: 'RS256', kid: jwk.kid, typ: 'JWT' })).toString('base64url'), Buffer.from(JSON.stringify(claims)).toString('base64url')].join('.');
        const signature = sign('RSA-SHA256', Buffer.from(encoded), privateKey).toString('base64url');
        return json({ id_token: `${encoded}.${fault === 'signature' ? signature.slice(0, -8) + 'AAAAAAAA' : signature}`, access_token: 'unused', token_type: 'Bearer' });
      }
      if (url.pathname === '/fixture/login') {
        const login = await loginAs(url.searchParams.get('subject') ?? random(), {
          username: url.searchParams.has('pending') ? null : url.searchParams.get('username') ?? `Fly_${random().slice(0, 12)}`,
          fault: url.searchParams.get('fault'), room: url.searchParams.get('room'),
        });
        const role = url.searchParams.get('role');
        if (login.authenticated && role && setRole) {
          if (!['user', 'admin'].includes(role)) return json({ error: 'Invalid fixture role' }, 400);
          await setRole(login.user.id, role); login.user.role = role;
        }
        return json(login);
      }
      if (url.pathname === '/fixture/health') return json({ status: 'ok' });
      if (url.pathname === '/fixture/shutdown' && req.method === 'POST') { json({ status: 'stopping' }); server.emit('fixture-shutdown'); return; }
      return json({ error: 'Not found' }, 404);
    } catch (error) { return json({ error: error.message }, 500); }
  });
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  issuer = `http://127.0.0.1:${server.address().port}`;
  async function loginAs(subject, { username = null, fault, room } = {}) {
    const start = await fetch(`${base}/api/auth/telegram${room ? `?room=${room}` : ''}`, { redirect: 'manual' });
    if (start.status !== 307) throw new Error(`Could not start OIDC: ${start.status}`);
    const binding = start.headers.getSetCookie()[0].split(';')[0];
    const auth = new URL(start.headers.get('location')); auth.searchParams.set('fixture_subject', subject);
    if (fault) auth.searchParams.set('fixture_fault', fault);
    const authorized = await fetch(auth, { redirect: 'manual' });
    const callback = await fetch(authorized.headers.get('location'), { redirect: 'manual', headers: { Cookie: binding } });
    const session = callback.headers.getSetCookie().find(cookie => /^lfs-session=/.test(cookie));
    if (!session) return { location: callback.headers.get('location'), authenticated: false };
    const cookie = session.split(';')[0];
    const me = await fetch(`${base}/api/auth/me`, { headers: { Cookie: cookie } }).then(r => r.json());
    if (username && !me.user.username) {
      const saved = await fetch(`${base}/api/profile`, { method: 'PUT', headers: { Cookie: cookie, Origin: base, 'X-CSRF-Token': me.csrfToken, 'Content-Type': 'application/json' }, body: JSON.stringify({ username }) });
      if (saved.status !== 200) throw new Error(`Fixture profile: ${saved.status}`);
      me.user = (await saved.json()).user;
    }
    return { cookie, ...me, location: callback.headers.get('location'), authenticated: true };
  }
  return { server, issuer, loginAs, close: () => new Promise(resolve => server.close(resolve)) };
}
