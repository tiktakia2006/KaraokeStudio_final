import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { afterEach, describe, it } from 'node:test';
import { RecordingsService } from '../src/services/recordings.js';

const CLIENT = 'service-client-001';
const m4a = (fill = 7) => Buffer.concat([
  Buffer.from([0, 0, 0, 24]),
  Buffer.from('ftypM4A '),
  Buffer.alloc(32, fill),
]);

const temporaryDirectories = new Set();
afterEach(() => {
  for (const directory of temporaryDirectories) fs.rmSync(directory, { recursive: true, force: true });
  temporaryDirectories.clear();
});

function setup({ upsert = () => {}, existing = null } = {}) {
  const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'karaoke-recordings-'));
  temporaryDirectories.add(directory);
  const rows = new Map(existing ? [[CLIENT, existing]] : []);
  let nextId = 1;
  const repository = {
    find: (_userId, clientId) => rows.get(clientId) ?? null,
    usage: () => ({ files: rows.size, bytes: [...rows.values()].reduce((sum, row) => sum + row.size_bytes, 0) }),
    upsert: (userId, item) => {
      upsert(userId, item);
      rows.set(item.clientId, {
        user_id: userId,
        client_id: item.clientId,
        file_name: item.fileName,
        size_bytes: item.sizeBytes,
        mime: item.mime,
        id: nextId++,
      });
    },
  };
  const service = new RecordingsService({
    recordings: repository,
    userData: { findPerformance: () => ({ id: 1 }) },
    config: {
      recordingsDir: directory,
      recordingMaxBytes: 1024,
      recordingQuotaBytes: 4096,
      recordingMaxFiles: 10,
    },
    now: () => 1_700_000_000_000,
  });
  return { service, directory, rows };
}

describe('RecordingsService: надійність файлового збереження', () => {
  it('прибирає новий файл, якщо запис метаданих у БД завершується помилкою', () => {
    const { service, directory } = setup({ upsert: () => { throw new Error('database unavailable'); } });
    assert.throws(() => service.put({ id: 7 }, CLIENT, m4a(), 'audio/mp4'), /database unavailable/);
    assert.deepEqual(fs.readdirSync(directory), []);
  });

  it('не видаляє попередній запис, якщо збереження заміни не вдалося', () => {
    const oldFile = '7-existing.bin';
    const { service, directory } = setup({
      existing: { file_name: oldFile, size_bytes: 64, mime: 'audio/mp4' },
      upsert: () => { throw new Error('database unavailable'); },
    });
    fs.writeFileSync(path.join(directory, oldFile), m4a(3));

    assert.throws(() => service.put({ id: 7 }, CLIENT, m4a(9), 'audio/mp4'), /database unavailable/);
    assert.deepEqual(fs.readdirSync(directory), [oldFile]);
    assert.deepEqual(fs.readFileSync(path.join(directory, oldFile)), m4a(3));
  });

  it('прибирає тимчасовий і цільовий файли після успішного збереження', () => {
    const { service, directory, rows } = setup();
    const result = service.put({ id: 7 }, CLIENT, m4a(), 'audio/mp4');
    assert.equal(result.item.clientId, CLIENT);
    assert.equal(rows.size, 1);
    assert.equal(fs.readdirSync(directory).length, 1);
    assert.ok(fs.existsSync(path.join(directory, rows.get(CLIENT).file_name)));
  });
});
