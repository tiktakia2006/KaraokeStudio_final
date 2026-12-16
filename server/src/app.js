import { createCors } from './http/cors.js';
import { createPipeline } from './http/pipeline.js';
import { RateLimiter } from './http/rateLimiter.js';
import { Router } from './http/router.js';
import { fetchJson } from './integrations/httpClient.js';
import { createItunesClient } from './integrations/itunes.js';
import { createLrclibClient } from './integrations/lrclib.js';
import { UpstreamThrottle } from './integrations/throttle.js';
import { LogBuffer } from './logger.js';
import { Metrics } from './metrics.js';
import { createReadiness } from './readiness.js';
import { RuntimeStats } from './runtime.js';
import { CacheRepository } from './repositories/cache.js';
import { RecordingsRepository } from './repositories/recordings.js';
import { RefreshTokensRepository } from './repositories/refreshTokens.js';
import { SongsRepository } from './repositories/songs.js';
import { UserDataRepository } from './repositories/userData.js';
import { UsersRepository } from './repositories/users.js';
import { registerAdminRoutes } from './routes/admin.js';
import { registerAuthRoutes } from './routes/auth.js';
import { registerIntegrationRoutes } from './routes/integrations.js';
import { registerRecordingRoutes } from './routes/recordings.js';
import { registerSongRoutes } from './routes/songs.js';
import { registerSyncRoutes } from './routes/sync.js';
import { registerSystemRoutes } from './routes/system.js';
import { AccountService } from './services/account.js';
import { AdminService } from './services/admin.js';
import { AuthService } from './services/auth.js';
import { MonotonicClock, readMaxStamp } from './services/clock.js';
import { IntegrationsService } from './services/integrations.js';
import { LeaderboardService } from './services/leaderboard.js';
import { RecordingsService } from './services/recordings.js';
import { SongsService } from './services/songs.js';
import { SyncService } from './services/sync.js';

export const SERVER_VERSION = '2.1.0';

export function buildContainer({ config, db, logger, now, fetchImpl, metrics, logBuffer, runtime }) {
  const clock = new MonotonicClock(now, readMaxStamp(db));
  const repositories = {
    users: new UsersRepository(db),
    refreshTokens: new RefreshTokensRepository(db),
    recordings: new RecordingsRepository(db),
    songs: new SongsRepository(db),
    userData: new UserDataRepository(db),
    cache: new CacheRepository(db),
  };
  const getJson = (url) =>
    fetchJson(url, {
      timeoutMs: config.upstreamTimeoutMs,
      retries: config.upstreamRetries,
      fetchImpl,
      headers: { 'User-Agent': config.userAgent },
    });
  const recordings = new RecordingsService({
    recordings: repositories.recordings,
    userData: repositories.userData,
    config,
    now,
  });
  const auth = new AuthService({
    users: repositories.users,
    refreshTokens: repositories.refreshTokens,
    recordings,
    config,
    now,
  });
  const services = {
    auth,
    recordings,
    account: new AccountService({ userData: repositories.userData, recordings }),
    songs: new SongsService({ songs: repositories.songs, clock }),
    sync: new SyncService({
      db,
      songs: repositories.songs,
      userData: repositories.userData,
      recordings,
      clock,
      config,
      now,
    }),
    leaderboard: new LeaderboardService({ songs: repositories.songs, userData: repositories.userData }),
    integrations: new IntegrationsService({
      cache: repositories.cache,
      lrclib: createLrclibClient({ baseUrl: config.lrclibBaseUrl, getJson }),
      itunes: createItunesClient({ baseUrl: config.itunesBaseUrl, getJson }),
      itunesThrottle: new UpstreamThrottle({ max: config.itunesMaxPerMinute, now }),
      config,
      now,
      logger,
      metrics,
    }),
  };
  services.admin = new AdminService({
    db,
    config,
    repositories,
    metrics,
    logBuffer,
    runtime,
    now,
    version: SERVER_VERSION,
  });
  return { clock, repositories, services };
}

export function createApp({ config, db, logger, now = () => Date.now(), fetchImpl, metrics, logBuffer, runtime }) {
  const appMetrics = metrics ?? new Metrics(now);
  const appLogBuffer = logBuffer ?? new LogBuffer(config.logBufferSize ?? 500);
  const appRuntime = runtime ?? new RuntimeStats();
  const container = buildContainer({
    config,
    db,
    logger,
    now,
    fetchImpl,
    metrics: appMetrics,
    logBuffer: appLogBuffer,
    runtime: appRuntime,
  });
  const { services, repositories } = container;
  const readiness = createReadiness({ db, config, runtime: appRuntime, now });
  const router = new Router();
  const deps = {
    services,
    db,
    repositories,
    now,
    config,
    metrics: appMetrics,
    runtime: appRuntime,
    readiness,
    version: SERVER_VERSION,
  };
  registerSystemRoutes(router, deps);
  registerAuthRoutes(router, deps);
  registerSongRoutes(router, deps);
  registerSyncRoutes(router, deps);
  registerIntegrationRoutes(router, deps);
  registerRecordingRoutes(router, deps);
  registerAdminRoutes(router, deps);
  const handler = createPipeline({
    router,
    services,
    config,
    limiter: new RateLimiter(config.rateLimit.windowMs, now),
    metrics: appMetrics,
    logger,
    cors: createCors(config),
    runtime: appRuntime,
  });
  return {
    handler,
    ...container,
    router,
    metrics: appMetrics,
    logBuffer: appLogBuffer,
    runtime: appRuntime,
    readiness,
    close: () => appRuntime.stop(),
  };
}
