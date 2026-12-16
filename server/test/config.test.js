import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import { ConfigError, DEFAULT_JWT_SECRET, assertValidConfig, loadConfig, validateConfig } from '../src/config.js';

const STRONG_SECRET = 'a'.repeat(40);
const PROD = { JWT_SECRET: STRONG_SECRET, ADMIN_USERNAMES: 'owner' };

describe('конфігурація сервера', () => {
  it('має працездатні значення за замовчуванням', () => {
    const config = loadConfig({});
    assert.equal(config.port, 8080);
    assert.deepEqual(config.adminUsernames, ['admin']);
    assert.equal(config.db.synchronous, 'NORMAL');
    assert.equal(config.maxInflight, 256);
    assert.ok(config.keepAliveTimeoutMs < config.headersTimeoutMs);
    assert.ok(config.headersTimeoutMs <= config.requestTimeoutMs);
    assert.deepEqual(validateConfig(config), { errors: [], warnings: [] });
  });

  it('читає змінні середовища й нормалізує списки', () => {
    const config = loadConfig({
      PORT: '9090',
      ADMIN_USERNAMES: ' Boss , second ',
      CORS_ORIGINS: 'https://a.example, https://b.example',
      TRUST_PROXY: 'true',
      DB_SYNCHRONOUS: 'full',
      DB_CACHE_KB: '4096',
    });
    assert.equal(config.port, 9090);
    assert.deepEqual(config.adminUsernames, ['boss', 'second']);
    assert.deepEqual(config.corsOrigins, ['https://a.example', 'https://b.example']);
    assert.equal(config.trustProxy, true);
    assert.equal(config.db.synchronous, 'FULL');
    assert.equal(config.db.cacheKb, 4096);
  });

  it('повідомляє про нечислові й некоректні значення замість мовчазної підміни', () => {
    const config = loadConfig({ PORT: 'abc', RATE_LIMIT_MAX: '12.5', TRUST_PROXY: 'так' });
    const { errors } = validateConfig(config);
    assert.ok(errors.some((message) => message.startsWith('PORT')));
    assert.ok(errors.some((message) => message.startsWith('RATE_LIMIT_MAX')));
    assert.ok(errors.some((message) => message.startsWith('TRUST_PROXY')));
  });

  it('перевіряє межі й взаємозв’язки значень', () => {
    const config = loadConfig({
      PORT: '70000',
      MAX_INFLIGHT: '0',
      KEEP_ALIVE_TIMEOUT_MS: '90000',
      HEADERS_TIMEOUT_MS: '60000',
      RECORDING_MAX_BYTES: '5000000',
      RECORDING_QUOTA_BYTES: '1000000',
      DB_SYNCHRONOUS: 'sometimes',
      LOG_LEVEL: 'verbose',
      CORS_ORIGINS: 'https://ok.example,not-an-origin,https://bad.example/path',
    });
    const text = validateConfig(config).errors.join('\n');
    assert.match(text, /PORT/);
    assert.match(text, /MAX_INFLIGHT/);
    assert.match(text, /HEADERS_TIMEOUT_MS/);
    assert.match(text, /RECORDING_QUOTA_BYTES/);
    assert.match(text, /DB_SYNCHRONOUS/);
    assert.match(text, /LOG_LEVEL/);
    assert.match(text, /not-an-origin/);
    assert.match(text, /bad\.example\/path/);
    assert.doesNotMatch(text, /ok\.example/);
  });

  it('у production вимагає власний довгий секрет і попереджає про ризики', () => {
    const weak = validateConfig(loadConfig({}), { production: true });
    assert.ok(weak.errors.some((message) => message.includes('JWT_SECRET')));
    const short = validateConfig(loadConfig({ JWT_SECRET: 'short-secret-1' }), { production: true });
    assert.ok(short.errors.some((message) => message.includes('32')));
    const good = validateConfig(loadConfig(PROD), { production: true });
    assert.deepEqual(good.errors, []);
    assert.ok(good.warnings.some((message) => message.includes('METRICS_TOKEN')));
    assert.ok(good.warnings.some((message) => message.includes('TRUST_PROXY')));
    const tidy = validateConfig(
      loadConfig({ ...PROD, METRICS_TOKEN: 'm', TRUST_PROXY: 'true', CORS_ORIGINS: 'https://a.example' }),
      { production: true },
    );
    assert.deepEqual(tidy.warnings, []);
    const open = validateConfig(loadConfig({ ...PROD, CORS_ORIGINS: '*' }), { production: true });
    assert.ok(open.warnings.some((message) => message.includes('CORS_ORIGINS')));
    const unsafe = validateConfig(loadConfig({ ...PROD, DB_SYNCHRONOUS: 'off' }), { production: true });
    assert.ok(unsafe.errors.some((message) => message.includes('OFF')));
  });

  it('у production не призначає адміністратором типове ім\'я admin', () => {
    const implicit = validateConfig(loadConfig({ JWT_SECRET: STRONG_SECRET }), { production: true });
    assert.ok(implicit.errors.some((message) => message.startsWith('ADMIN_USERNAMES')));
    for (const name of ['admin', 'Root', 'administrator', 'owner,admin']) {
      const risky = validateConfig(loadConfig({ JWT_SECRET: STRONG_SECRET, ADMIN_USERNAMES: name }), { production: true });
      assert.ok(risky.errors.some((message) => message.includes('передбачувані')), name);
    }
    const explicit = validateConfig(loadConfig({ JWT_SECRET: STRONG_SECRET, ADMIN_USERNAMES: 'tarasprov' }), { production: true });
    assert.deepEqual(explicit.errors, []);
  });

  it('assertValidConfig кидає ConfigError зі списком проблем і повертає попередження', () => {
    assert.throws(
      () => assertValidConfig(loadConfig({ PORT: 'x', JWT_SECRET: DEFAULT_JWT_SECRET }), { production: true }),
      (error) => error instanceof ConfigError && error.problems.length >= 2 && /PORT/.test(error.message),
    );
    const warnings = assertValidConfig(loadConfig(PROD), { production: true });
    assert.ok(Array.isArray(warnings));
  });

  it('зливає перевизначення з вкладеними налаштуваннями', () => {
    const config = loadConfig({}, { rateLimit: { max: 5 }, db: { cacheKb: 1 }, maxInflight: 3 });
    assert.equal(config.rateLimit.max, 5);
    assert.equal(config.rateLimit.authMax, 20);
    assert.equal(config.db.cacheKb, 1);
    assert.equal(config.db.synchronous, 'NORMAL');
    assert.equal(config.maxInflight, 3);
  });
});
