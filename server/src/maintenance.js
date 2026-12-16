import fs from 'node:fs';
import path from 'node:path';
import { checkIntegrity, checkpointWal, optimizeDatabase } from './db/database.js';

export function purgeExpired({ repositories, now }) {
  const current = now();
  return {
    cache: repositories.cache.purgeExpired(current),
    refreshTokens: repositories.refreshTokens.purge(current, current - 7 * 24 * 3600 * 1000),
  };
}

export function tuneDatabase(db) {
  optimizeDatabase(db);
  return checkpointWal(db, 'PASSIVE');
}

export function backupDatabase(db, dir, { keep, now = () => Date.now() }) {
  fs.mkdirSync(dir, { recursive: true });
  const stamp = new Date(now()).toISOString().replace(/[:.]/g, '-');
  const target = path.join(dir, `karaoke-${stamp}.db`);
  if (fs.existsSync(target)) fs.rmSync(target);
  db.exec(`VACUUM INTO '${target.replace(/'/g, "''")}'`);
  const files = fs
    .readdirSync(dir)
    .filter((name) => /^karaoke-.*\.db$/.test(name))
    .sort();
  const removed = [];
  while (files.length > keep) {
    const oldest = files.shift();
    fs.rmSync(path.join(dir, oldest));
    removed.push(oldest);
  }
  return { file: target, removed };
}

export function startMaintenance({ db, repositories, config, logger, metrics, now = () => Date.now() }) {
  const timers = [];
  const every = (milliseconds, name, work) => {
    if (milliseconds <= 0) return;
    const timer = setInterval(() => {
      try {
        work();
      } catch (error) {
        logger.error(`${name} failed`, { reason: error.message });
        metrics?.count(`${name.replace(/\s+/g, '_')}_failed`);
      }
    }, milliseconds);
    timer.unref();
    timers.push(timer);
  };
  every(config.maintenanceIntervalMinutes * 60_000, 'maintenance', () => {
    const purged = purgeExpired({ repositories, now });
    const checkpoint = tuneDatabase(db);
    logger.info('maintenance', { ...purged, walFrames: checkpoint.walFrames, checkpointed: checkpoint.checkpointed });
  });
  every(config.backupIntervalHours * 3_600_000, 'backup', () => {
    const result = backupDatabase(db, config.backupDir, { keep: config.backupKeep, now });
    logger.info('backup created', { file: result.file, removed: result.removed.length });
  });
  every(config.integrityIntervalHours * 3_600_000, 'integrity check', () => {
    const report = checkIntegrity(db);
    if (report.ok) {
      logger.info('integrity check passed', { check: report.check });
      return;
    }
    metrics?.count('integrity_failed');
    logger.error('integrity check failed', { messages: report.messages.slice(0, 5), foreignKeyViolations: report.foreignKeyViolations });
  });
  return () => timers.forEach((timer) => clearInterval(timer));
}
