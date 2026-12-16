import { randomUUID } from 'node:crypto';
import { pathToFileURL } from 'node:url';

function wavBytes() {
  const data = Buffer.alloc(3200);
  const header = Buffer.alloc(44);
  header.write('RIFF', 0, 'latin1');
  header.writeUInt32LE(36 + data.length, 4);
  header.write('WAVEfmt ', 8, 'latin1');
  header.writeUInt32LE(16, 16);
  header.writeUInt16LE(1, 20);
  header.writeUInt16LE(1, 22);
  header.writeUInt32LE(16_000, 24);
  header.writeUInt32LE(32_000, 28);
  header.writeUInt16LE(2, 32);
  header.writeUInt16LE(16, 34);
  header.write('data', 36, 'latin1');
  header.writeUInt32LE(data.length, 40);
  return Buffer.concat([header, data]);
}

export async function runSmoke(baseUrl, { log = () => {}, timeoutMs = 10_000 } = {}) {
  const results = [];
  let token = null;
  const call = async (method, path, { body, raw, headers = {}, auth = true } = {}) => {
    const init = { method, headers: { ...headers }, signal: AbortSignal.timeout(timeoutMs) };
    if (auth && token) init.headers.Authorization = `Bearer ${token}`;
    if (raw) init.body = raw;
    else if (body !== undefined) {
      init.headers['Content-Type'] = 'application/json';
      init.body = JSON.stringify(body);
    }
    const response = await fetch(baseUrl + path, init);
    const buffer = Buffer.from(await response.arrayBuffer());
    let json = null;
    if (buffer.length > 0 && (response.headers.get('content-type') ?? '').includes('json')) json = JSON.parse(buffer.toString('utf8'));
    return { status: response.status, headers: response.headers, json, buffer };
  };
  const step = async (name, work) => {
    const started = performance.now();
    try {
      await work();
      const ms = Math.round(performance.now() - started);
      results.push({ name, ok: true, ms });
      log(`OK   ${name} (${ms} мс)`);
    } catch (error) {
      results.push({ name, ok: false, ms: Math.round(performance.now() - started), error: error.message });
      log(`FAIL ${name}: ${error.message}`);
    }
  };
  const expect = (condition, message) => {
    if (!condition) throw new Error(message);
  };
  const username = `smoke_${randomUUID().slice(0, 8)}`;
  const password = 'smoke-password-1';
  const clientId = randomUUID();
  let refreshToken = null;

  await step('GET /health', async () => {
    const reply = await call('GET', '/health');
    expect(reply.status === 200 && reply.json.status === 'ok', `статус ${reply.status}`);
  });
  await step('GET /ready', async () => {
    const reply = await call('GET', '/ready');
    expect(reply.status === 200 && reply.json.ready === true, `не готовий: ${JSON.stringify(reply.json)}`);
  });
  await step('GET /api/v1/meta', async () => {
    const reply = await call('GET', '/api/v1/meta');
    expect(reply.status === 200 && reply.json.apiVersion === 1 && reply.json.songs > 0, 'некоректні метадані');
  });
  await step('GET /api/v1/openapi.json', async () => {
    const reply = await call('GET', '/api/v1/openapi.json');
    expect(reply.status === 200 && reply.json.openapi, 'немає специфікації');
  });
  await step('Реєстрація', async () => {
    const reply = await call('POST', '/api/v1/auth/register', { body: { username, password }, auth: false });
    expect(reply.status === 201, `статус ${reply.status}`);
    token = reply.json.token;
    refreshToken = reply.json.refreshToken;
    expect(token && refreshToken, 'немає токенів');
  });
  await step('Вхід', async () => {
    const reply = await call('POST', '/api/v1/auth/login', { body: { username, password }, auth: false });
    expect(reply.status === 200 && reply.json.token, `статус ${reply.status}`);
    token = reply.json.token;
    refreshToken = reply.json.refreshToken;
  });
  await step('Оновлення токена', async () => {
    const reply = await call('POST', '/api/v1/auth/refresh', { body: { refreshToken }, auth: false });
    expect(reply.status === 200 && reply.json.token, `статус ${reply.status}`);
    token = reply.json.token;
    refreshToken = reply.json.refreshToken;
  });
  let slug = null;
  await step('Каталог і ETag', async () => {
    const reply = await call('GET', '/api/v1/songs?limit=5');
    expect(reply.status === 200 && reply.json.items.length > 0, 'каталог порожній');
    slug = reply.json.items[0].slug;
    const etag = reply.headers.get('etag');
    expect(etag, 'немає ETag');
    const cached = await call('GET', '/api/v1/songs?limit=5', { headers: { 'If-None-Match': etag } });
    expect(cached.status === 304, `очікувалось 304, отримано ${cached.status}`);
  });
  const at = Date.now();
  await step('Синхронізація: push', async () => {
    const reply = await call('POST', '/api/v1/sync/push', {
      body: {
        changes: [
          { type: 'favorite', op: 'upsert', songSlug: slug, at },
          { type: 'performance', op: 'upsert', clientId, songSlug: slug, performedAt: at - 60_000, durationMs: 60_000, score: 88, at },
        ],
      },
    });
    expect(reply.status === 200, `статус ${reply.status}`);
    expect(reply.json.results.every((item) => item.status === 'applied'), JSON.stringify(reply.json.results));
  });
  await step('Синхронізація: pull', async () => {
    const reply = await call('GET', '/api/v1/sync/pull?since=0');
    expect(reply.status === 200, `статус ${reply.status}`);
    const types = reply.json.changes.map((change) => change.type).sort();
    expect(types.includes('favorite') && types.includes('performance'), `отримано ${types.join(',')}`);
  });
  await step('Рейтинг пісні', async () => {
    const reply = await call('GET', `/api/v1/songs/${slug}/leaderboard`);
    expect(reply.status === 200 && reply.json.items.length >= 1, 'рейтинг порожній');
  });
  await step('Запис голосу: завантаження, читання, видалення', async () => {
    const audio = wavBytes();
    const put = await call('PUT', `/api/v1/recordings/${clientId}`, { raw: audio, headers: { 'Content-Type': 'audio/wav' } });
    expect(put.status === 201, `PUT ${put.status}`);
    const get = await call('GET', `/api/v1/recordings/${clientId}`);
    expect(get.status === 200 && get.buffer.equals(audio), 'вміст запису не збігається');
    const remove = await call('DELETE', `/api/v1/recordings/${clientId}`);
    expect(remove.status === 204, `DELETE ${remove.status}`);
  });
  await step('Експорт даних', async () => {
    const reply = await call('GET', '/api/v1/auth/export');
    expect(reply.status === 200 && reply.json.user.username === username, 'експорт не містить користувача');
  });
  await step('Вихід і видалення облікового запису', async () => {
    const remove = await call('DELETE', '/api/v1/auth/me', { body: { password } });
    expect(remove.status === 204, `статус ${remove.status}`);
    const after = await call('GET', '/api/v1/auth/me');
    expect(after.status === 401, `після видалення очікувалось 401, отримано ${after.status}`);
  });
  return { ok: results.every((item) => item.ok), results };
}

if (import.meta.url === pathToFileURL(process.argv[1] ?? '').href) {
  const urlFlag = process.argv.indexOf('--url');
  const baseUrl = (urlFlag >= 0 ? process.argv[urlFlag + 1] : process.env.SMOKE_URL ?? 'http://127.0.0.1:8080').replace(/\/$/, '');
  console.log(`Перевірка розгорнутого сервера: ${baseUrl}`);
  const report = await runSmoke(baseUrl, { log: (line) => console.log(line) });
  const failed = report.results.filter((item) => !item.ok).length;
  console.log(`Кроків: ${report.results.length}, помилок: ${failed}`);
  process.exit(report.ok ? 0 : 1);
}
