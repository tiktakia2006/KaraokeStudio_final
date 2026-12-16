import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import { inspectDatabase } from '../tools/dbcheck.js';
import { runSmoke } from '../tools/smoke.js';
import { startServer } from './helpers.js';

describe('службові інструменти', () => {
  it('smoke-перевірка проходить усі кроки проти живого сервера', async () => {
    const s = await startServer({ config: { rateLimit: { max: 10_000, authMax: 10_000 } } });
    try {
      const report = await runSmoke(s.baseUrl);
      assert.deepEqual(report.results.filter((item) => !item.ok), []);
      assert.ok(report.results.length >= 14);
    } finally {
      await s.close();
    }
  });

  it('smoke-перевірка повідомляє про недоступний сервер', async () => {
    const report = await runSmoke('http://127.0.0.1:1', { timeoutMs: 500 });
    assert.equal(report.ok, false);
    assert.ok(report.results.every((item) => item.error));
  });

  it('dbcheck формує звіт про таблиці, міграції та цілісність', async () => {
    const s = await startServer();
    await s.register('inspect_user');
    const report = inspectDatabase(s.db, ':memory:');
    assert.equal(report.integrity.ok, true);
    assert.equal(report.migrations.upToDate, true);
    assert.ok(report.indexes >= 5);
    assert.equal(report.tables.find((table) => table.name === 'users').rows, 1);
    await s.close();
  });
});
