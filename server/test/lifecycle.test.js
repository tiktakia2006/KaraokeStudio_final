import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { after, before, describe, it } from 'node:test';
import { fileURLToPath } from 'node:url';
import { sendJson, startUpstream } from './helpers.js';

const entry = path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'src', 'index.js');

function launch(env) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'karaoke-life-'));
  const child = spawn(process.execPath, ['--disable-warning=ExperimentalWarning', entry], {
    env: {
      PATH: process.env.PATH,
      PORT: '0',
      HOST: '127.0.0.1',
      DB_PATH: path.join(dir, 'karaoke.db'),
      RECORDINGS_DIR: path.join(dir, 'recordings'),
      BACKUP_DIR: path.join(dir, 'backups'),
      LOG_LEVEL: 'info',
      ...env,
    },
    stdio: ['ignore', 'pipe', 'pipe'],
  });
  const lines = [];
  let buffer = '';
  const waiters = [];
  child.stdout.on('data', (chunk) => {
    buffer += chunk.toString('utf8');
    let index;
    while ((index = buffer.indexOf('\n')) >= 0) {
      const line = buffer.slice(0, index);
      buffer = buffer.slice(index + 1);
      try {
        lines.push(JSON.parse(line));
      } catch {
        continue;
      }
      for (const waiter of waiters.splice(0)) waiter();
    }
  });
  const exited = new Promise((resolve) => child.once('exit', (code, signal) => resolve({ code, signal })));
  const waitFor = (message, timeoutMs = 8000) =>
    new Promise((resolve, reject) => {
      const timer = setTimeout(() => reject(new Error(`не дочекалися «${message}»: ${JSON.stringify(lines.slice(-3))}`)), timeoutMs);
      const check = () => {
        const found = lines.find((entry) => entry.message === message);
        if (found) {
          clearTimeout(timer);
          resolve(found);
        } else {
          waiters.push(check);
        }
      };
      check();
    });
  return { child, lines, exited, waitFor, dir };
}

describe('життєвий цикл процесу сервера', () => {
  const dirs = [];
  after(() => dirs.forEach((dir) => fs.rmSync(dir, { recursive: true, force: true })));

  it('запускається, відповідає на /ready і завершується за SIGTERM з кодом 0', async () => {
    const run = launch({});
    dirs.push(run.dir);
    const started = await run.waitFor('server started');
    const response = await fetch(`http://127.0.0.1:${started.port}/ready`);
    assert.equal(response.status, 200);
    const report = await response.json();
    assert.deepEqual(report.checks, { database: 'ok', storage: 'ok', lifecycle: 'ok' });
    run.child.kill('SIGTERM');
    const result = await run.exited;
    assert.equal(result.code, 0);
    const complete = await run.waitFor('shutdown complete');
    assert.equal(complete.interruptedRequests, 0);
    assert.ok(fs.existsSync(path.join(run.dir, 'karaoke.db')));
  });

  it('не вирізає запит, що вже виконується, під час коректної зупинки', async () => {
    const upstream = await startUpstream();
    upstream.on('/api/get', (req, res) =>
      setTimeout(
        () => sendJson(res, 200, { trackName: 'Пісня', artistName: 'Виконавець', duration: 48, plainLyrics: 'рядок', syncedLyrics: '[00:01.00]рядок' }),
        500,
      ),
    );
    const run = launch({ SHUTDOWN_GRACE_MS: '5000', LRCLIB_URL: upstream.baseUrl, UPSTREAM_TIMEOUT_MS: '4000' });
    dirs.push(run.dir);
    after(() => upstream.close());
    const started = await run.waitFor('server started');
    const base = `http://127.0.0.1:${started.port}`;
    const registered = await fetch(`${base}/api/v1/auth/register`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ username: 'drain_user', password: 'password123' }),
    });
    assert.equal(registered.status, 201);
    const { token } = await registered.json();
    const pending = fetch(`${base}/api/v1/integrations/lyrics?title=Test&artist=Band`, { headers: { Authorization: `Bearer ${token}` } });
    for (let attempt = 0; attempt < 100 && upstream.hitsFor('/api/get').length === 0; attempt += 1) {
      await new Promise((resolve) => setTimeout(resolve, 20));
    }
    assert.equal(upstream.hitsFor('/api/get').length, 1);
    run.child.kill('SIGTERM');
    const response = await pending;
    assert.equal(response.status, 200);
    assert.equal((await response.json()).found, true);
    assert.equal(response.headers.get('connection'), 'close');
    const result = await run.exited;
    assert.equal(result.code, 0);
  });

  it('у production відмовляється стартувати з типовим JWT_SECRET', async () => {
    const run = launch({ NODE_ENV: 'production' });
    dirs.push(run.dir);
    const failure = await run.waitFor('invalid configuration');
    assert.ok(failure.problems.some((problem) => problem.includes('JWT_SECRET')));
    const result = await run.exited;
    assert.equal(result.code, 1);
  });

  it('відмовляється стартувати з некоректним числом у змінній середовища', async () => {
    const run = launch({ RATE_LIMIT_MAX: 'багато' });
    dirs.push(run.dir);
    const failure = await run.waitFor('invalid configuration');
    assert.ok(failure.problems.some((problem) => problem.startsWith('RATE_LIMIT_MAX')));
    assert.equal((await run.exited).code, 1);
  });

  it('повідомляє про зайнятий порт і завершується з кодом 1', async () => {
    const first = launch({});
    dirs.push(first.dir);
    const started = await first.waitFor('server started');
    const second = launch({ PORT: String(started.port) });
    dirs.push(second.dir);
    const failure = await second.waitFor('server failed to start');
    assert.equal(failure.code, 'EADDRINUSE');
    assert.equal((await second.exited).code, 1);
    first.child.kill('SIGTERM');
    await first.exited;
  });
});
