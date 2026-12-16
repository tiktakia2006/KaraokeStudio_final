import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { describe, it } from 'node:test';
import { allowHeader } from '../src/http/pipeline.js';
import { etagFor, matchesEtag } from '../src/http/send.js';
import { sendJson, startServer, startUpstream } from './helpers.js';

describe('конвеєр обробки запиту', () => {
  it('приймає коректний X-Request-Id від клієнта й замінює некоректний', async () => {
    const s = await startServer();
    const own = await s.request('GET', '/api/v1/meta', { headers: { 'X-Request-Id': 'trace-12345678' } });
    assert.equal(own.headers.get('x-request-id'), 'trace-12345678');
    const forged = await s.request('GET', '/api/v1/meta', { headers: { 'X-Request-Id': 'bad id with spaces' } });
    assert.notEqual(forged.headers.get('x-request-id'), 'bad id with spaces');
    assert.match(forged.headers.get('x-request-id'), /^[0-9a-f-]{36}$/);
    const missing = await s.request('GET', '/api/v1/nothing', { headers: { 'X-Request-Id': 'trace-87654321' } });
    assert.equal(missing.json.requestId, 'trace-87654321');
    await s.close();
  });

  it('відповідає на HEAD заголовками GET без тіла', async () => {
    const s = await startServer();
    const get = await s.request('GET', '/api/v1/meta');
    const head = await s.request('HEAD', '/api/v1/meta');
    assert.equal(head.status, 200);
    assert.equal(head.text, '');
    assert.equal(head.headers.get('content-length'), String(Buffer.byteLength(get.text)));
    assert.equal(head.headers.get('content-type'), get.headers.get('content-type'));
    assert.equal((await s.request('HEAD', '/health')).status, 200);
    assert.equal((await s.request('HEAD', '/api/v1/auth/login')).status, 405);
    await s.close();
  });

  it('відповідає на OPTIONS переліком дозволених методів', async () => {
    const s = await startServer();
    const songs = await s.request('OPTIONS', '/api/v1/songs');
    assert.equal(songs.status, 204);
    const allow = songs.headers.get('allow').split(', ').sort();
    assert.deepEqual(allow, ['GET', 'HEAD', 'OPTIONS', 'POST']);
    assert.equal((await s.request('OPTIONS', '/api/v1/nothing')).status, 404);
    assert.deepEqual(allowHeader(['POST']).split(', ').sort(), ['OPTIONS', 'POST']);
    await s.close();
  });

  it('за замовчуванням не додає заголовків CORS', async () => {
    const s = await startServer();
    const response = await s.request('GET', '/api/v1/meta', { headers: { Origin: 'https://site.example' } });
    assert.equal(response.headers.get('access-control-allow-origin'), null);
    await s.close();
  });

  it('обробляє preflight і додає CORS лише для дозволених origin', async () => {
    const s = await startServer({ config: { corsOrigins: ['https://app.example'], corsMaxAgeSeconds: 120 } });
    const preflight = await s.request('OPTIONS', '/api/v1/sync/push', {
      headers: {
        Origin: 'https://app.example',
        'Access-Control-Request-Method': 'POST',
        'Access-Control-Request-Headers': 'authorization, content-type',
      },
    });
    assert.equal(preflight.status, 204);
    assert.equal(preflight.headers.get('access-control-allow-origin'), 'https://app.example');
    assert.match(preflight.headers.get('access-control-allow-methods'), /POST/);
    assert.match(preflight.headers.get('access-control-allow-headers'), /Authorization/);
    assert.equal(preflight.headers.get('access-control-max-age'), '120');
    assert.equal(preflight.headers.get('vary'), 'Origin');

    const foreign = await s.request('OPTIONS', '/api/v1/sync/push', {
      headers: { Origin: 'https://evil.example', 'Access-Control-Request-Method': 'POST' },
    });
    assert.equal(foreign.status, 204);
    assert.equal(foreign.headers.get('access-control-allow-origin'), null);

    const normal = await s.request('GET', '/api/v1/meta', { headers: { Origin: 'https://app.example' } });
    assert.equal(normal.headers.get('access-control-allow-origin'), 'https://app.example');
    assert.match(normal.headers.get('access-control-expose-headers'), /X-Request-Id/);
    const failed = await s.request('GET', '/api/v1/nothing', { headers: { Origin: 'https://app.example' } });
    assert.equal(failed.status, 404);
    assert.equal(failed.headers.get('access-control-allow-origin'), 'https://app.example');
    const rejected = await s.request('GET', '/api/v1/meta', { headers: { Origin: 'https://evil.example' } });
    assert.equal(rejected.headers.get('access-control-allow-origin'), null);
    await s.close();
  });

  it('дозволяє будь-який origin для значення *', async () => {
    const s = await startServer({ config: { corsOrigins: ['*'] } });
    const response = await s.request('GET', '/api/v1/meta', { headers: { Origin: 'https://any.example' } });
    assert.equal(response.headers.get('access-control-allow-origin'), '*');
    await s.close();
  });

  it('розпізнає ETag зі списку, зі слабким префіксом і зірочкою', async () => {
    const tag = etagFor('{"a":1}');
    assert.ok(matchesEtag(tag, tag));
    assert.ok(matchesEtag(`W/"other", ${tag}`, tag));
    assert.ok(matchesEtag(tag.replace('W/', ''), tag));
    assert.ok(matchesEtag('*', tag));
    assert.ok(!matchesEtag('W/"other"', tag));
    assert.ok(!matchesEtag(undefined, tag));
    const s = await startServer();
    const first = await s.request('GET', '/api/v1/songs?limit=3');
    const etag = first.headers.get('etag');
    assert.equal((await s.request('GET', '/api/v1/songs?limit=3', { headers: { 'If-None-Match': `W/"x", ${etag}` } })).status, 304);
    assert.equal((await s.request('GET', '/api/v1/songs?limit=3', { headers: { 'If-None-Match': '*' } })).status, 304);
    assert.equal((await s.request('GET', '/api/v1/songs?limit=3', { headers: { 'If-None-Match': 'W/"x"' } })).status, 200);
    await s.close();
  });

  it('віддає Content-Length для JSON-відповідей', async () => {
    const s = await startServer();
    const response = await s.request('GET', '/api/v1/meta');
    assert.equal(response.headers.get('content-length'), String(Buffer.byteLength(response.text)));
    await s.close();
  });

  it('відсікає зайве навантаження відповіддю 503, але не чіпає службові маршрути', async () => {
    const upstream = await startUpstream();
    upstream.on('/api/get', (req, res) =>
      setTimeout(() => sendJson(res, 200, { trackName: 'Пісня', artistName: 'Виконавець', duration: 48, plainLyrics: 'рядок' }), 400),
    );
    const s = await startServer({ config: { maxInflight: 2, lrclibBaseUrl: upstream.baseUrl, upstreamTimeoutMs: 3000 } });
    const { token } = await s.register('shed_user');
    const burst = await Promise.all(
      Array.from({ length: 6 }, (_, index) => s.request('GET', `/api/v1/integrations/lyrics?title=Song${index}`, { token })),
    );
    const accepted = burst.filter((response) => response.status === 200);
    const shed = burst.filter((response) => response.status === 503);
    assert.ok(accepted.length >= 2, `прийнято ${accepted.length}`);
    assert.ok(shed.length >= 1, 'жоден запит не відсічено');
    assert.equal(shed[0].json.error.code, 'overloaded');
    assert.equal(shed[0].headers.get('retry-after'), '1');
    assert.ok(s.app.runtime.shed >= shed.length);
    const during = await Promise.all([
      s.request('GET', '/api/v1/integrations/lyrics?title=Slow1', { token }),
      s.request('GET', '/api/v1/integrations/lyrics?title=Slow2', { token }),
      s.request('GET', '/api/v1/integrations/lyrics?title=Slow3', { token }),
      s.request('GET', '/health'),
      s.request('GET', '/ready'),
    ]);
    assert.equal(during[3].status, 200);
    assert.equal(during[4].status, 200);
    assert.equal(s.app.runtime.inflight, 0);
    await s.close();
    await upstream.close();
  });

  it('після початку зупинки повідомляє про неготовність і закриває з’єднання', async () => {
    const s = await startServer();
    assert.equal((await s.request('GET', '/ready')).status, 200);
    s.app.runtime.draining = true;
    const ready = await s.request('GET', '/ready');
    assert.equal(ready.status, 503);
    assert.equal(ready.json.status, 'not_ready');
    assert.equal(ready.json.checks.lifecycle, 'draining');
    assert.equal(ready.headers.get('connection'), 'close');
    assert.equal((await s.request('GET', '/health')).status, 200);
    await s.close();
  });
});

describe('готовність /ready', () => {
  it('повідомляє про непримінені міграції', async () => {
    const s = await startServer();
    s.db.prepare('DELETE FROM schema_migrations WHERE version = 2').run();
    const response = await s.request('GET', '/ready');
    assert.equal(response.status, 503);
    assert.equal(response.json.checks.database, 'migrations_pending');
    await s.close();
  });

  it('повідомляє про недоступне сховище записів', async () => {
    const file = path.join(fs.mkdtempSync(path.join(os.tmpdir(), 'karaoke-ready-')), 'occupied');
    fs.writeFileSync(file, 'x');
    const s = await startServer({ config: { recordingsDir: path.join(file, 'recordings') } });
    const response = await s.request('GET', '/ready');
    assert.equal(response.status, 503);
    assert.equal(response.json.checks.storage, 'unavailable');
    await s.close();
    fs.rmSync(path.dirname(file), { recursive: true, force: true });
  });

  it('не потребує токена й не вичерпує ліміт частоти', async () => {
    const s = await startServer({ config: { rateLimit: { max: 2 } } });
    for (let i = 0; i < 8; i += 1) assert.equal((await s.request('GET', '/ready')).status, 200);
    await s.close();
  });
});
