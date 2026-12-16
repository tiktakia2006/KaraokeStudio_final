import http from 'node:http';
import { setTimeout as delay } from 'node:timers/promises';
import { createApp } from './app.js';
import { closeDatabase, openDatabase } from './db/database.js';
import { LogBuffer, createLogger } from './logger.js';
import { startMaintenance } from './maintenance.js';
import { seedIfEmpty } from './seed/index.js';

export function createHttpServer({ app, config, logger }) {
  const server = http.createServer((req, res) => {
    app.handler(req, res).catch((error) => {
      logger.error('fatal handler error', { stack: error.stack });
      res.destroy();
    });
  });
  server.keepAliveTimeout = config.keepAliveTimeoutMs;
  server.headersTimeout = config.headersTimeoutMs;
  server.requestTimeout = config.requestTimeoutMs;
  return server;
}

function listen(server, { port, host }) {
  return new Promise((resolve, reject) => {
    server.once('error', reject);
    server.listen(port, host, () => {
      server.off('error', reject);
      resolve(server.address().port);
    });
  });
}

export async function startService({ config, logger, logBuffer, fetchImpl, now }) {
  const buffer = logBuffer ?? new LogBuffer(config.logBufferSize);
  const log = logger ?? createLogger(config.logLevel, undefined, buffer);
  const db = openDatabase(config.dbPath, undefined, config.db);
  const app = createApp({ config, db, logger: log, logBuffer: buffer, fetchImpl, now });
  if (config.seedOnStart) {
    const added = seedIfEmpty({ songs: app.repositories.songs, clock: app.clock });
    if (added) log.info('catalog seeded', { songs: added });
  }
  const stopMaintenance = startMaintenance({ db, repositories: app.repositories, config, logger: log, metrics: app.metrics });
  const server = createHttpServer({ app, config, logger: log });
  let port;
  try {
    port = await listen(server, config);
  } catch (error) {
    stopMaintenance();
    app.close();
    closeDatabase(db);
    throw error;
  }
  log.info('server started', { host: config.host, port, db: config.dbPath });

  let closing = null;
  async function close(reason = 'shutdown') {
    if (closing) return closing;
    closing = (async () => {
      log.info('shutting down', { reason });
      app.runtime.draining = true;
      stopMaintenance();
      const closed = new Promise((resolve) => server.close(() => resolve()));
      server.closeIdleConnections();
      const deadline = Date.now() + config.shutdownGraceMs;
      while (app.runtime.inflight > 0 && Date.now() < deadline) {
        await delay(20);
        server.closeIdleConnections();
      }
      const interrupted = app.runtime.inflight;
      server.closeAllConnections();
      await closed;
      app.close();
      closeDatabase(db);
      log.info('shutdown complete', { interruptedRequests: interrupted });
    })();
    return closing;
  }

  return { server, app, db, port, baseUrl: `http://${config.host === '0.0.0.0' ? '127.0.0.1' : config.host}:${port}`, close };
}
