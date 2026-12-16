import path from 'node:path';

export const DEFAULT_JWT_SECRET = 'dev-secret-change-me';
const WELL_KNOWN_ADMIN_NAMES = ['admin', 'root', 'administrator'];

const SYNCHRONOUS_MODES = ['OFF', 'NORMAL', 'FULL', 'EXTRA'];
const MEGABYTE = 1024 * 1024;

export class ConfigError extends Error {
  constructor(problems) {
    super(`Некоректне налаштування сервера:\n${problems.map((problem) => `  - ${problem}`).join('\n')}`);
    this.name = 'ConfigError';
    this.problems = problems;
  }
}

function reader(env, problems) {
  const toInt = (name, fallback) => {
    const raw = env[name];
    if (raw === undefined || raw === '') return fallback;
    if (!/^-?\d+$/.test(String(raw).trim())) {
      problems.push(`${name}: очікується ціле число, отримано «${raw}»`);
      return fallback;
    }
    return Number.parseInt(raw, 10);
  };
  const toList = (name) =>
    (env[name] ?? '')
      .split(',')
      .map((item) => item.trim())
      .filter(Boolean);
  const toBool = (name, fallback) => {
    const raw = env[name];
    if (raw === undefined || raw === '') return fallback;
    if (raw === 'true' || raw === 'false') return raw === 'true';
    problems.push(`${name}: очікується true або false, отримано «${raw}»`);
    return fallback;
  };
  return { toInt, toList, toBool };
}

export function loadConfig(env = process.env, overrides = {}) {
  const problems = [];
  const { toInt, toList, toBool } = reader(env, problems);
  const admins = toList('ADMIN_USERNAMES').map((name) => name.toLowerCase());
  const base = {
    port: toInt('PORT', 8080),
    host: env.HOST ?? '0.0.0.0',
    dbPath: env.DB_PATH ?? path.resolve('data', 'karaoke.db'),
    jwtSecret: env.JWT_SECRET ?? DEFAULT_JWT_SECRET,
    accessTokenTtlSeconds: toInt('ACCESS_TOKEN_TTL_SECONDS', 3600),
    refreshTokenTtlSeconds: toInt('REFRESH_TOKEN_TTL_SECONDS', 30 * 24 * 3600),
    maxFailedLogins: toInt('MAX_FAILED_LOGINS', 5),
    lockoutSeconds: toInt('LOCKOUT_SECONDS', 900),
    adminUsernames: admins.length ? admins : ['admin'],
    adminUsernamesExplicit: admins.length > 0,
    rateLimit: {
      windowMs: toInt('RATE_LIMIT_WINDOW_MS', 60_000),
      max: toInt('RATE_LIMIT_MAX', 240),
      authMax: toInt('RATE_LIMIT_AUTH_MAX', 20),
      integrationsMax: toInt('RATE_LIMIT_INTEGRATIONS_MAX', 30),
    },
    trustProxy: toBool('TRUST_PROXY', false),
    corsOrigins: toList('CORS_ORIGINS'),
    corsMaxAgeSeconds: toInt('CORS_MAX_AGE_SECONDS', 600),
    maxInflight: toInt('MAX_INFLIGHT', 256),
    keepAliveTimeoutMs: toInt('KEEP_ALIVE_TIMEOUT_MS', 61_000),
    headersTimeoutMs: toInt('HEADERS_TIMEOUT_MS', 65_000),
    requestTimeoutMs: toInt('REQUEST_TIMEOUT_MS', 300_000),
    shutdownGraceMs: toInt('SHUTDOWN_GRACE_MS', 10_000),
    lrclibBaseUrl: env.LRCLIB_URL ?? 'https://lrclib.net',
    itunesBaseUrl: env.ITUNES_URL ?? 'https://itunes.apple.com',
    userAgent: env.UPSTREAM_USER_AGENT ?? 'KaraokeStudio/1.0 (+https://github.com/tiktakia2006/KaraokeStudio)',
    itunesMaxPerMinute: toInt('ITUNES_MAX_PER_MINUTE', 20),
    upstreamTimeoutMs: toInt('UPSTREAM_TIMEOUT_MS', 6000),
    upstreamRetries: toInt('UPSTREAM_RETRIES', 1),
    cacheTtlSeconds: toInt('CACHE_TTL_SECONDS', 86_400),
    negativeCacheTtlSeconds: toInt('NEGATIVE_CACHE_TTL_SECONDS', 3_600),
    logLevel: env.LOG_LEVEL ?? 'info',
    seedOnStart: env.SEED_ON_START !== 'false',
    maxBodyBytes: toInt('MAX_BODY_BYTES', 1_000_000),
    recordingsDir: env.RECORDINGS_DIR ?? path.resolve('data', 'recordings'),
    recordingMaxBytes: toInt('RECORDING_MAX_BYTES', 25 * MEGABYTE),
    recordingQuotaBytes: toInt('RECORDING_QUOTA_BYTES', 200 * MEGABYTE),
    recordingMaxFiles: toInt('RECORDING_MAX_FILES', 200),
    metricsToken: env.METRICS_TOKEN ?? '',
    logBufferSize: toInt('LOG_BUFFER_SIZE', 500),
    backupDir: env.BACKUP_DIR ?? path.resolve('data', 'backups'),
    backupIntervalHours: toInt('BACKUP_INTERVAL_HOURS', 24),
    backupKeep: toInt('BACKUP_KEEP', 7),
    maintenanceIntervalMinutes: toInt('MAINTENANCE_INTERVAL_MINUTES', 60),
    integrityIntervalHours: toInt('INTEGRITY_INTERVAL_HOURS', 24),
    maxSyncChanges: 200,
    pullPageSize: 500,
    db: {
      synchronous: (env.DB_SYNCHRONOUS ?? 'NORMAL').toUpperCase(),
      cacheKb: toInt('DB_CACHE_KB', 16_384),
      mmapMb: toInt('DB_MMAP_MB', 128),
      journalSizeLimitMb: toInt('DB_JOURNAL_SIZE_LIMIT_MB', 64),
      walAutocheckpoint: toInt('DB_WAL_AUTOCHECKPOINT', 1000),
      busyTimeoutMs: toInt('DB_BUSY_TIMEOUT_MS', 5000),
      statementCache: toInt('DB_STATEMENT_CACHE', 128),
    },
  };
  const config = {
    ...base,
    ...overrides,
    rateLimit: { ...base.rateLimit, ...(overrides.rateLimit ?? {}) },
    db: { ...base.db, ...(overrides.db ?? {}) },
  };
  Object.defineProperty(config, 'parseProblems', { value: problems, enumerable: false });
  return config;
}

const ORIGIN_PATTERN = /^https?:\/\/[^\s/?#]+$/i;
const LOG_LEVELS = ['debug', 'info', 'warn', 'error', 'silent'];

export function validateConfig(config, { production = false } = {}) {
  const errors = [...(config.parseProblems ?? [])];
  const warnings = [];
  const require = (condition, message) => {
    if (!condition) errors.push(message);
  };
  const positive = (name, value) => require(Number.isInteger(value) && value > 0, `${name}: очікується додатне ціле число`);
  const atLeastZero = (name, value) => require(Number.isInteger(value) && value >= 0, `${name}: очікується невід’ємне ціле число`);

  require(Number.isInteger(config.port) && config.port >= 0 && config.port <= 65_535, 'PORT: очікується число від 0 до 65535');
  positive('ACCESS_TOKEN_TTL_SECONDS', config.accessTokenTtlSeconds);
  require(config.refreshTokenTtlSeconds >= config.accessTokenTtlSeconds, 'REFRESH_TOKEN_TTL_SECONDS: має бути не меншим за термін токена доступу');
  positive('MAX_FAILED_LOGINS', config.maxFailedLogins);
  positive('LOCKOUT_SECONDS', config.lockoutSeconds);
  positive('RATE_LIMIT_WINDOW_MS', config.rateLimit.windowMs);
  positive('RATE_LIMIT_MAX', config.rateLimit.max);
  positive('RATE_LIMIT_AUTH_MAX', config.rateLimit.authMax);
  positive('RATE_LIMIT_INTEGRATIONS_MAX', config.rateLimit.integrationsMax);
  positive('MAX_INFLIGHT', config.maxInflight);
  positive('MAX_BODY_BYTES', config.maxBodyBytes);
  positive('RECORDING_MAX_BYTES', config.recordingMaxBytes);
  require(config.recordingQuotaBytes >= config.recordingMaxBytes, 'RECORDING_QUOTA_BYTES: має бути не меншою за RECORDING_MAX_BYTES');
  positive('RECORDING_MAX_FILES', config.recordingMaxFiles);
  positive('SHUTDOWN_GRACE_MS', config.shutdownGraceMs);
  positive('KEEP_ALIVE_TIMEOUT_MS', config.keepAliveTimeoutMs);
  positive('HEADERS_TIMEOUT_MS', config.headersTimeoutMs);
  positive('REQUEST_TIMEOUT_MS', config.requestTimeoutMs);
  require(config.headersTimeoutMs > config.keepAliveTimeoutMs, 'HEADERS_TIMEOUT_MS: має бути більшим за KEEP_ALIVE_TIMEOUT_MS');
  require(config.requestTimeoutMs >= config.headersTimeoutMs, 'REQUEST_TIMEOUT_MS: має бути не меншим за HEADERS_TIMEOUT_MS');
  atLeastZero('BACKUP_INTERVAL_HOURS', config.backupIntervalHours);
  atLeastZero('MAINTENANCE_INTERVAL_MINUTES', config.maintenanceIntervalMinutes);
  atLeastZero('INTEGRITY_INTERVAL_HOURS', config.integrityIntervalHours);
  positive('BACKUP_KEEP', config.backupKeep);
  atLeastZero('CORS_MAX_AGE_SECONDS', config.corsMaxAgeSeconds);
  require(SYNCHRONOUS_MODES.includes(config.db.synchronous), `DB_SYNCHRONOUS: допустимі значення ${SYNCHRONOUS_MODES.join(', ')}`);
  atLeastZero('DB_CACHE_KB', config.db.cacheKb);
  atLeastZero('DB_MMAP_MB', config.db.mmapMb);
  atLeastZero('DB_JOURNAL_SIZE_LIMIT_MB', config.db.journalSizeLimitMb);
  positive('DB_WAL_AUTOCHECKPOINT', config.db.walAutocheckpoint);
  atLeastZero('DB_BUSY_TIMEOUT_MS', config.db.busyTimeoutMs);
  positive('DB_STATEMENT_CACHE', config.db.statementCache);
  require(LOG_LEVELS.includes(config.logLevel), `LOG_LEVEL: допустимі значення ${LOG_LEVELS.join(', ')}`);
  for (const origin of config.corsOrigins) {
    require(origin === '*' || ORIGIN_PATTERN.test(origin), `CORS_ORIGINS: «${origin}» не схоже на origin виду https://example.com`);
  }
  require(typeof config.jwtSecret === 'string' && config.jwtSecret.length >= 8, 'JWT_SECRET: щонайменше 8 символів');

  if (production) {
    require(config.jwtSecret !== DEFAULT_JWT_SECRET, 'JWT_SECRET: у production потрібне власне значення, не типове');
    require(config.jwtSecret.length >= 32, 'JWT_SECRET: у production потрібно щонайменше 32 символи');
    require(config.adminUsernamesExplicit, 'ADMIN_USERNAMES: у production імена адміністраторів треба задати явно');
    require(
      !config.adminUsernames.some((name) => WELL_KNOWN_ADMIN_NAMES.includes(name)),
      'ADMIN_USERNAMES: у production не можна використовувати передбачувані імена (admin, root, administrator), їх може зареєструвати будь-хто',
    );
    require(config.db.synchronous !== 'OFF', 'DB_SYNCHRONOUS: значення OFF у production може зіпсувати базу при збої живлення');
    if (config.corsOrigins.includes('*')) warnings.push('CORS_ORIGINS: «*» дозволяє запити з будь-якого сайту');
    if (!config.metricsToken) warnings.push('METRICS_TOKEN не задано: метрики доступні лише адміністратору');
    if (!config.trustProxy) warnings.push('TRUST_PROXY=false: за зворотним проксі ліміти частоти рахуватимуться за адресою проксі');
    if (config.backupIntervalHours === 0) warnings.push('BACKUP_INTERVAL_HOURS=0: автоматичні копії бази вимкнено');
  }
  return { errors, warnings };
}

export function assertValidConfig(config, options) {
  const { errors, warnings } = validateConfig(config, options);
  if (errors.length) throw new ConfigError(errors);
  return warnings;
}
