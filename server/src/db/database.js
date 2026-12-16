import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { DatabaseSync } from 'node:sqlite';
import { StatementCache } from './statements.js';

const defaultMigrationsDir = path.join(path.dirname(fileURLToPath(import.meta.url)), 'migrations');

export const DEFAULT_TUNING = {
  synchronous: 'NORMAL',
  cacheKb: 16_384,
  mmapMb: 128,
  journalSizeLimitMb: 64,
  walAutocheckpoint: 1000,
  busyTimeoutMs: 5000,
  statementCache: 128,
};

const SYNCHRONOUS_MODES = new Set(['OFF', 'NORMAL', 'FULL', 'EXTRA']);
const CHECKPOINT_MODES = new Set(['PASSIVE', 'FULL', 'RESTART', 'TRUNCATE']);
const caches = new WeakMap();
const depths = new WeakMap();

const integer = (value, name) => {
  if (!Number.isInteger(value) || value < 0) throw new RangeError(`${name}: очікується невід’ємне ціле число`);
  return value;
};

export function applyPragmas(db, tuning = {}) {
  const options = { ...DEFAULT_TUNING, ...tuning };
  if (!SYNCHRONOUS_MODES.has(options.synchronous)) throw new RangeError(`synchronous: недопустиме значення ${options.synchronous}`);
  db.exec('PRAGMA journal_mode = WAL');
  db.exec('PRAGMA foreign_keys = ON');
  db.exec(`PRAGMA busy_timeout = ${integer(options.busyTimeoutMs, 'busyTimeoutMs')}`);
  db.exec(`PRAGMA synchronous = ${options.synchronous}`);
  db.exec('PRAGMA temp_store = MEMORY');
  db.exec(`PRAGMA cache_size = -${integer(options.cacheKb, 'cacheKb')}`);
  db.exec(`PRAGMA mmap_size = ${integer(options.mmapMb, 'mmapMb') * 1024 * 1024}`);
  db.exec(`PRAGMA journal_size_limit = ${integer(options.journalSizeLimitMb, 'journalSizeLimitMb') * 1024 * 1024}`);
  db.exec(`PRAGMA wal_autocheckpoint = ${integer(options.walAutocheckpoint, 'walAutocheckpoint')}`);
}

export function migrate(db, dir = defaultMigrationsDir) {
  db.exec(
    'CREATE TABLE IF NOT EXISTS schema_migrations (version INTEGER PRIMARY KEY, name TEXT NOT NULL, applied_at INTEGER NOT NULL)',
  );
  const applied = new Set(db.prepare('SELECT version FROM schema_migrations').all().map((row) => row.version));
  const executed = [];
  for (const file of listMigrations(dir)) {
    const version = Number.parseInt(file, 10);
    if (applied.has(version)) continue;
    const sql = fs.readFileSync(path.join(dir, file), 'utf8');
    db.exec('BEGIN');
    try {
      db.exec(sql);
      db.prepare('INSERT INTO schema_migrations (version, name, applied_at) VALUES (?, ?, ?)').run(version, file, Date.now());
      db.exec('COMMIT');
      executed.push(file);
    } catch (error) {
      db.exec('ROLLBACK');
      throw new Error(`Міграція ${file} не виконана: ${error.message}`);
    }
  }
  return executed;
}

export function listMigrations(dir = defaultMigrationsDir) {
  return fs
    .readdirSync(dir)
    .filter((name) => /^\d+_.+\.sql$/.test(name))
    .sort();
}

export function migrationStatus(db, dir = defaultMigrationsDir) {
  const expected = listMigrations(dir).map((file) => Number.parseInt(file, 10));
  const applied = db.prepare('SELECT version FROM schema_migrations ORDER BY version').all().map((row) => row.version);
  const pending = expected.filter((version) => !applied.includes(version));
  return { expected, applied, pending, upToDate: pending.length === 0 };
}

export function openDatabase(dbPath, migrationsDir = defaultMigrationsDir, tuning = {}) {
  if (dbPath !== ':memory:') fs.mkdirSync(path.dirname(dbPath), { recursive: true });
  const db = new DatabaseSync(dbPath);
  applyPragmas(db, tuning);
  migrate(db, migrationsDir);
  caches.set(db, new StatementCache(db, tuning.statementCache ?? DEFAULT_TUNING.statementCache));
  return db;
}

export function cachedStatement(db, sql) {
  let cache = caches.get(db);
  if (!cache) {
    cache = new StatementCache(db);
    caches.set(db, cache);
  }
  return cache.get(sql);
}

export function statementCacheStats(db) {
  return caches.get(db)?.stats() ?? { size: 0, limit: 0, hits: 0, misses: 0 };
}

export function inTransaction(db, work) {
  const depth = depths.get(db) ?? 0;
  const nested = depth > 0;
  const savepoint = `sp_${depth}`;
  db.exec(nested ? `SAVEPOINT ${savepoint}` : 'BEGIN IMMEDIATE');
  depths.set(db, depth + 1);
  try {
    const result = work();
    if (result && typeof result.then === 'function') {
      throw new TypeError('inTransaction: функція в транзакції має бути синхронною');
    }
    db.exec(nested ? `RELEASE ${savepoint}` : 'COMMIT');
    return result;
  } catch (error) {
    db.exec(nested ? `ROLLBACK TO ${savepoint}; RELEASE ${savepoint}` : 'ROLLBACK');
    throw error;
  } finally {
    depths.set(db, depth);
  }
}

export function checkIntegrity(db, { full = false } = {}) {
  const check = full ? 'integrity_check' : 'quick_check';
  const messages = db
    .prepare(`PRAGMA ${check}`)
    .all()
    .map((row) => String(Object.values(row)[0]));
  const foreignKeyViolations = db.prepare('PRAGMA foreign_key_check').all().length;
  return {
    ok: messages.length === 1 && messages[0] === 'ok' && foreignKeyViolations === 0,
    check,
    messages,
    foreignKeyViolations,
  };
}

export function checkpointWal(db, mode = 'PASSIVE') {
  if (!CHECKPOINT_MODES.has(mode)) throw new RangeError(`wal_checkpoint: недопустимий режим ${mode}`);
  const row = db.prepare(`PRAGMA wal_checkpoint(${mode})`).get();
  return { busy: row.busy === 1, walFrames: row.log, checkpointed: row.checkpointed };
}

export function optimizeDatabase(db) {
  db.exec('PRAGMA optimize');
}

export function databaseInfo(db) {
  const value = (pragma) => {
    const row = db.prepare(`PRAGMA ${pragma}`).get();
    return row ? Object.values(row)[0] : null;
  };
  const pageSize = value('page_size');
  const pageCount = value('page_count');
  const freePages = value('freelist_count');
  return {
    journalMode: value('journal_mode'),
    synchronous: value('synchronous'),
    foreignKeys: value('foreign_keys') === 1,
    pageSize,
    pageCount,
    freePages,
    sizeBytes: pageSize * pageCount,
    freeBytes: pageSize * freePages,
    cacheSize: value('cache_size'),
    mmapSize: value('mmap_size'),
    walAutocheckpoint: value('wal_autocheckpoint'),
    busyTimeoutMs: value('busy_timeout'),
  };
}

export function walFileSize(dbPath) {
  if (!dbPath || dbPath === ':memory:') return 0;
  try {
    return fs.statSync(`${dbPath}-wal`).size;
  } catch {
    return 0;
  }
}

export function closeDatabase(db) {
  try {
    optimizeDatabase(db);
    if (databaseInfo(db).journalMode === 'wal') checkpointWal(db, 'TRUNCATE');
  } catch {
    caches.delete(db);
  } finally {
    caches.get(db)?.clear();
    try {
      db.close();
    } catch {
      caches.delete(db);
    }
  }
}
