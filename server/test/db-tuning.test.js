import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { describe, it } from 'node:test';
import {
  applyPragmas,
  cachedStatement,
  checkIntegrity,
  checkpointWal,
  closeDatabase,
  databaseInfo,
  inTransaction,
  listMigrations,
  migrate,
  migrationStatus,
  openDatabase,
  optimizeDatabase,
  statementCacheStats,
  walFileSize,
} from '../src/db/database.js';
import { StatementCache } from '../src/db/statements.js';

const tempDir = () => fs.mkdtempSync(path.join(os.tmpdir(), 'karaoke-dbt-'));
const addUser = (db, name) =>
  db.prepare("INSERT INTO users (username, password_hash, nickname, created_at) VALUES (?, 'h', 'n', 1)").run(name);
const countUsers = (db) => db.prepare('SELECT COUNT(*) AS n FROM users').get().n;

describe('налаштування SQLite', () => {
  it('вмикає WAL, зовнішні ключі й задані параметри пам’яті для файлової бази', () => {
    const dir = tempDir();
    const db = openDatabase(path.join(dir, 'k.db'), undefined, { cacheKb: 2048, mmapMb: 16, synchronous: 'FULL', busyTimeoutMs: 1234 });
    const info = databaseInfo(db);
    assert.equal(info.journalMode, 'wal');
    assert.equal(info.foreignKeys, true);
    assert.equal(info.cacheSize, -2048);
    assert.equal(info.mmapSize, 16 * 1024 * 1024);
    assert.equal(info.synchronous, 2);
    assert.equal(info.busyTimeoutMs, 1234);
    closeDatabase(db);
    fs.rmSync(dir, { recursive: true, force: true });
  });

  it('відхиляє небезпечні значення замість підстановки в SQL', () => {
    const db = openDatabase(':memory:');
    assert.throws(() => applyPragmas(db, { synchronous: 'NORMAL; DROP TABLE users' }), RangeError);
    assert.throws(() => applyPragmas(db, { cacheKb: -1 }), RangeError);
    assert.throws(() => applyPragmas(db, { busyTimeoutMs: '5; SELECT 1' }), RangeError);
    assert.equal(countUsers(db), 0);
    closeDatabase(db);
  });

  it('керує розміром WAL: контрольна точка скидає файл', () => {
    const dir = tempDir();
    const file = path.join(dir, 'k.db');
    const db = openDatabase(file, undefined, { walAutocheckpoint: 100_000 });
    for (let i = 0; i < 200; i += 1) addUser(db, `user${i}`);
    assert.ok(walFileSize(file) > 0);
    const result = checkpointWal(db, 'TRUNCATE');
    assert.equal(result.busy, false);
    assert.equal(walFileSize(file), 0);
    assert.throws(() => checkpointWal(db, 'DROP'), RangeError);
    assert.equal(walFileSize(':memory:'), 0);
    closeDatabase(db);
    fs.rmSync(dir, { recursive: true, force: true });
  });

  it('виконує PRAGMA optimize без помилок і безпечно закривається двічі', () => {
    const db = openDatabase(':memory:');
    optimizeDatabase(db);
    closeDatabase(db);
    closeDatabase(db);
  });
});

describe('кеш підготовлених запитів', () => {
  it('повторно використовує запит і рахує влучання', () => {
    const db = openDatabase(':memory:');
    const cache = new StatementCache(db, 2);
    const first = cache.get('SELECT 1 AS n');
    assert.strictEqual(cache.get('SELECT 1 AS n'), first);
    assert.deepEqual(cache.stats(), { size: 1, limit: 2, hits: 1, misses: 1 });
    closeDatabase(db);
  });

  it('витісняє найдавніший запит при переповненні', () => {
    const db = openDatabase(':memory:');
    const cache = new StatementCache(db, 2);
    const a = cache.get('SELECT 1');
    cache.get('SELECT 2');
    cache.get('SELECT 1');
    cache.get('SELECT 3');
    assert.equal(cache.stats().size, 2);
    assert.strictEqual(cache.get('SELECT 1'), a);
    const misses = cache.stats().misses;
    cache.get('SELECT 2');
    assert.equal(cache.stats().misses, misses + 1);
    cache.clear();
    assert.equal(cache.stats().size, 0);
    closeDatabase(db);
  });

  it('прив’язаний до бази: статистика доступна через cachedStatement', () => {
    const db = openDatabase(':memory:', undefined, { statementCache: 8 });
    cachedStatement(db, 'SELECT 1');
    cachedStatement(db, 'SELECT 1');
    const stats = statementCacheStats(db);
    assert.equal(stats.limit, 8);
    assert.equal(stats.hits, 1);
    assert.equal(stats.misses, 1);
    closeDatabase(db);
  });
});

describe('транзакції', () => {
  it('підтримує вкладені виклики через точки збереження', () => {
    const db = openDatabase(':memory:');
    inTransaction(db, () => {
      addUser(db, 'outer');
      assert.throws(() =>
        inTransaction(db, () => {
          addUser(db, 'inner');
          throw new Error('inner failed');
        }),
      );
      addUser(db, 'after');
    });
    const names = db.prepare('SELECT username FROM users ORDER BY id').all().map((row) => row.username);
    assert.deepEqual(names, ['outer', 'after']);
    closeDatabase(db);
  });

  it('відкочує зовнішню транзакцію разом із вкладеною', () => {
    const db = openDatabase(':memory:');
    assert.throws(() =>
      inTransaction(db, () => {
        inTransaction(db, () => addUser(db, 'inner'));
        throw new Error('outer failed');
      }),
    );
    assert.equal(countUsers(db), 0);
    inTransaction(db, () => addUser(db, 'fresh'));
    assert.equal(countUsers(db), 1);
    closeDatabase(db);
  });

  it('забороняє асинхронну функцію всередині транзакції', () => {
    const db = openDatabase(':memory:');
    assert.throws(() => inTransaction(db, async () => addUser(db, 'async')), TypeError);
    assert.equal(countUsers(db), 0);
    inTransaction(db, () => addUser(db, 'sync'));
    assert.equal(countUsers(db), 1);
    closeDatabase(db);
  });
});

describe('цілісність і міграції', () => {
  it('quick_check і integrity_check проходять на чистій базі', () => {
    const db = openDatabase(':memory:');
    assert.deepEqual(checkIntegrity(db), { ok: true, check: 'quick_check', messages: ['ok'], foreignKeyViolations: 0 });
    assert.equal(checkIntegrity(db, { full: true }).check, 'integrity_check');
    closeDatabase(db);
  });

  it('знаходить порушення зовнішніх ключів', () => {
    const db = openDatabase(':memory:');
    db.exec('PRAGMA foreign_keys = OFF');
    db.prepare('INSERT INTO favorites (user_id, song_id, client_at, updated_at) VALUES (99, 99, 1, 1)').run();
    db.exec('PRAGMA foreign_keys = ON');
    const report = checkIntegrity(db);
    assert.equal(report.ok, false);
    assert.equal(report.foreignKeyViolations, 2);
    closeDatabase(db);
  });

  it('показує статус міграцій і відкочує зіпсовану міграцію цілком', () => {
    const dir = tempDir();
    fs.writeFileSync(path.join(dir, '001_first.sql'), 'CREATE TABLE a (id INTEGER PRIMARY KEY);');
    fs.writeFileSync(path.join(dir, 'notes.txt'), 'не міграція');
    const db = openDatabase(':memory:', dir);
    assert.deepEqual(listMigrations(dir), ['001_first.sql']);
    assert.deepEqual(migrationStatus(db, dir), { expected: [1], applied: [1], pending: [], upToDate: true });
    fs.writeFileSync(path.join(dir, '002_broken.sql'), 'CREATE TABLE b (id INTEGER PRIMARY KEY); INSERT INTO missing VALUES (1);');
    assert.equal(migrationStatus(db, dir).upToDate, false);
    assert.throws(() => migrate(db, dir), /002_broken\.sql/);
    assert.equal(db.prepare("SELECT COUNT(*) AS n FROM sqlite_master WHERE name = 'b'").get().n, 0);
    assert.deepEqual(migrationStatus(db, dir).pending, [2]);
    closeDatabase(db);
    fs.rmSync(dir, { recursive: true, force: true });
  });
});
