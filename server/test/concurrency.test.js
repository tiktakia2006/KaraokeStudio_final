import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { describe, it } from 'node:test';
import { closeDatabase, inTransaction, openDatabase } from '../src/db/database.js';
import { startServer } from './helpers.js';

const SLUGS = ['morning-wave', 'neon-dance', 'quiet-river'];

describe('паралельні запити', () => {
  it('зберігає зміни багатьох користувачів без втрат і з унікальними мітками', async () => {
    const s = await startServer({ config: { rateLimit: { max: 10_000, authMax: 10_000 } } });
    const users = await Promise.all(Array.from({ length: 12 }, (_, index) => s.register(`parallel_${index}`)));
    const at = Date.now();
    await Promise.all(
      users.flatMap(({ token }, userIndex) =>
        Array.from({ length: 5 }, (_, round) =>
          s.request('POST', '/api/v1/sync/push', {
            token,
            body: {
              changes: [
                { type: 'favorite', op: round % 2 === 0 ? 'upsert' : 'delete', songSlug: SLUGS[round % 3], at: at + round },
                {
                  type: 'performance',
                  op: 'upsert',
                  clientId: `parallel-u${userIndex}-r${round}`,
                  songSlug: SLUGS[round % 3],
                  performedAt: at - round * 1000,
                  durationMs: 40_000 + round,
                  score: 50 + round,
                  at: at + round,
                },
              ],
            },
          }),
        ),
      ),
    );
    for (const { token } of users) {
      const pulled = await s.request('GET', '/api/v1/sync/pull?since=0', { token });
      assert.equal(pulled.status, 200);
      assert.equal(pulled.json.changes.filter((change) => change.type === 'performance' && !change.deleted).length, 5);
    }
    const stamps = s.db
      .prepare('SELECT updated_at FROM performances UNION ALL SELECT updated_at FROM favorites')
      .all()
      .map((row) => row.updated_at);
    assert.equal(new Set(stamps).size, stamps.length);
    await s.close();
  });

  it('виконує однакову зміну ідемпотентно при гонці однакових запитів', async () => {
    const s = await startServer({ config: { rateLimit: { max: 10_000 } } });
    const { token } = await s.register('same_change');
    const change = {
      type: 'performance',
      op: 'upsert',
      clientId: 'race-client-1',
      songSlug: 'morning-wave',
      performedAt: 1_700_000_000_000,
      durationMs: 48_000,
      score: 91,
      at: Date.now(),
    };
    const replies = await Promise.all(
      Array.from({ length: 20 }, () => s.request('POST', '/api/v1/sync/push', { token, body: { changes: [change] } })),
    );
    assert.ok(replies.every((reply) => reply.status === 200));
    assert.equal(s.db.prepare('SELECT COUNT(*) AS n FROM performances').get().n, 1);
    await s.close();
  });

  it('читання не блокуються відкритою транзакцією запису на іншому з’єднанні', async () => {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'karaoke-wal-'));
    const file = path.join(dir, 'k.db');
    const writer = openDatabase(file);
    const reader = openDatabase(file, undefined, { busyTimeoutMs: 100 });
    const count = (db) => db.prepare('SELECT COUNT(*) AS n FROM users').get().n;
    writer.exec('BEGIN IMMEDIATE');
    writer.prepare("INSERT INTO users (username, password_hash, nickname, created_at) VALUES ('w', 'h', 'n', 1)").run();
    assert.equal(count(reader), 0);
    assert.throws(() => inTransaction(reader, () => 0), /locked|busy/i);
    writer.exec('COMMIT');
    assert.equal(count(reader), 1);
    inTransaction(reader, () => reader.prepare("INSERT INTO users (username, password_hash, nickname, created_at) VALUES ('r', 'h', 'n', 1)").run());
    assert.equal(count(writer), 2);
    closeDatabase(reader);
    closeDatabase(writer);
    fs.rmSync(dir, { recursive: true, force: true });
  });
});
