import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import { RuntimeStats } from '../src/runtime.js';
import { startServer } from './helpers.js';

const metricValue = (text, name) => {
  const line = text.split('\n').find((row) => row.startsWith(`${name} `));
  return line ? Number(line.split(' ')[1]) : undefined;
};

describe('спостережуваність', () => {
  it('віддає метрики виконання, бази й кешу запитів', async () => {
    const s = await startServer({ config: { metricsToken: 'scrape-secret' } });
    await s.request('GET', '/api/v1/songs?genre=pop');
    await s.request('GET', '/api/v1/songs?genre=rock');
    await s.request('GET', '/api/v1/songs?genre=pop');
    const scraped = await s.request('GET', '/metrics', { headers: { Authorization: 'Bearer scrape-secret' } });
    assert.equal(scraped.status, 200);
    for (const name of [
      'karaoke_inflight_requests',
      'karaoke_inflight_requests_peak',
      'karaoke_draining',
      'karaoke_process_resident_bytes',
      'karaoke_process_heap_used_bytes',
      'karaoke_event_loop_delay_p99_ms',
      'karaoke_db_size_bytes',
      'karaoke_db_wal_bytes',
      'karaoke_db_free_bytes',
      'karaoke_statement_cache_hits',
      'karaoke_statement_cache_misses',
      'karaoke_statement_cache_size',
    ]) {
      assert.notEqual(metricValue(scraped.text, name), undefined, `немає метрики ${name}`);
    }
    assert.ok(metricValue(scraped.text, 'karaoke_inflight_requests') >= 1);
    assert.ok(metricValue(scraped.text, 'karaoke_statement_cache_hits') >= 1);
    assert.ok(metricValue(scraped.text, 'karaoke_process_resident_bytes') > 1_000_000);
    await s.close();
  });

  it('показує стан виконання й бази в статистиці адміністратора', async () => {
    const s = await startServer({ config: { adminUsernames: ['root'] } });
    const { token } = await s.register('root');
    const stats = await s.request('GET', '/api/v1/admin/stats', { token });
    assert.equal(stats.status, 200);
    assert.equal(stats.json.runtime.draining, false);
    assert.ok(stats.json.runtime.inflight >= 1);
    assert.ok(stats.json.runtime.rssBytes > 0);
    assert.equal(stats.json.database.journalMode, 'memory');
    assert.equal(typeof stats.json.database.statementCache.hits, 'number');
    await s.close();
  });

  it('лічильник запитів у польоті коректно зменшується', async () => {
    const stats = new RuntimeStats({ monitorLoop: false });
    stats.requestStarted();
    stats.requestStarted();
    stats.requestFinished();
    assert.equal(stats.snapshot().inflight, 1);
    assert.equal(stats.snapshot().peakInflight, 2);
    assert.deepEqual(stats.loopDelay(), { p99: 0, max: 0 });
    stats.stop();
  });

  it('вимірює затримку циклу подій', async () => {
    const stats = new RuntimeStats();
    const until = Date.now() + 120;
    while (Date.now() < until);
    await new Promise((resolve) => setTimeout(resolve, 60));
    assert.ok(stats.loopDelay().max > 0);
    stats.stop();
  });
});
