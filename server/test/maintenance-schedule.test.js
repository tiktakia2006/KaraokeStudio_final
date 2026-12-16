import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { describe, it } from 'node:test';
import { closeDatabase, openDatabase } from '../src/db/database.js';
import { clientAddress } from '../src/http/clientAddress.js';
import { Metrics } from '../src/metrics.js';
import { purgeExpired, startMaintenance, tuneDatabase } from '../src/maintenance.js';
import { startServer } from './helpers.js';

const collector = () => {
  const entries = [];
  const record = (level) => (message, fields = {}) => entries.push({ level, message, ...fields });
  return { entries, logger: { debug: record('debug'), info: record('info'), warn: record('warn'), error: record('error') } };
};

const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

describe('планове обслуговування', () => {
  it('за розкладом очищає застарілі дані, створює копії й перевіряє цілісність', async () => {
    const s = await startServer();
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'karaoke-sched-'));
    const { entries, logger } = collector();
    const stop = startMaintenance({
      db: s.db,
      repositories: s.app.repositories,
      config: { maintenanceIntervalMinutes: 0.0004, backupIntervalHours: 0.00001, integrityIntervalHours: 0.00001, backupDir: dir, backupKeep: 2 },
      logger,
      metrics: new Metrics(() => Date.now()),
    });
    await wait(400);
    stop();
    const messages = new Set(entries.map((entry) => entry.message));
    assert.ok(messages.has('maintenance'));
    assert.ok(messages.has('backup created'));
    assert.ok(messages.has('integrity check passed'));
    assert.ok(fs.readdirSync(dir).length <= 2);
    await s.close();
    fs.rmSync(dir, { recursive: true, force: true });
  });

  it('фіксує збій завдання в журналі й метриках, не зупиняючи процес', async () => {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'karaoke-sched-'));
    const db = openDatabase(':memory:');
    const { entries, logger } = collector();
    const metrics = new Metrics(() => Date.now());
    const stop = startMaintenance({
      db,
      repositories: { cache: { purgeExpired: () => 0 }, refreshTokens: { purge: () => 0 } },
      config: { maintenanceIntervalMinutes: 0, backupIntervalHours: 0, integrityIntervalHours: 0.00001, backupDir: dir, backupKeep: 1 },
      logger,
      metrics,
    });
    db.exec('PRAGMA foreign_keys = OFF');
    db.prepare('INSERT INTO favorites (user_id, song_id, client_at, updated_at) VALUES (50, 50, 1, 1)').run();
    await wait(150);
    stop();
    assert.ok(entries.some((entry) => entry.message === 'integrity check failed' && entry.foreignKeyViolations === 2));
    assert.match(metrics.render({}), /integrity_failed/);
    closeDatabase(db);
    const broken = openDatabase(':memory:');
    const failing = collector();
    const stopBroken = startMaintenance({
      db: broken,
      repositories: { cache: { purgeExpired: () => 0 }, refreshTokens: { purge: () => 0 } },
      config: { maintenanceIntervalMinutes: 0, backupIntervalHours: 0, integrityIntervalHours: 0.00001, backupDir: dir, backupKeep: 1 },
      logger: failing.logger,
      metrics,
    });
    broken.close();
    await wait(150);
    stopBroken();
    assert.ok(failing.entries.some((entry) => entry.level === 'error' && entry.message === 'integrity check failed'));
    fs.rmSync(dir, { recursive: true, force: true });
  });

  it('purgeExpired і tuneDatabase повертають підсумки роботи', async () => {
    const s = await startServer();
    const purged = purgeExpired({ repositories: s.app.repositories, now: () => Date.now() });
    assert.deepEqual(Object.keys(purged).sort(), ['cache', 'refreshTokens']);
    const checkpoint = tuneDatabase(s.db);
    assert.equal(typeof checkpoint.walFrames, 'number');
    await s.close();
  });
});

describe('адреса клієнта', () => {
  const request = (forwarded) => ({ headers: forwarded ? { 'x-forwarded-for': forwarded } : {}, socket: { remoteAddress: '10.0.0.5' } });

  it('бере адресу сокета, якщо проксі не довірений', () => {
    assert.equal(clientAddress(request('1.2.3.4'), { trustProxy: false }), '10.0.0.5');
  });

  it('бере першу адресу з X-Forwarded-For за довіреного проксі', () => {
    assert.equal(clientAddress(request('1.2.3.4, 10.0.0.1'), { trustProxy: true }), '1.2.3.4');
    assert.equal(clientAddress(request(''), { trustProxy: true }), '10.0.0.5');
  });
});
