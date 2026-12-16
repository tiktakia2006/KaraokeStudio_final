import fs from 'node:fs';
import path from 'node:path';
import { migrationStatus } from './db/database.js';

function nearestExisting(target) {
  let current = path.resolve(target);
  while (!fs.existsSync(current)) {
    const parent = path.dirname(current);
    if (parent === current) break;
    current = parent;
  }
  return current;
}

function writable(target) {
  try {
    const existing = nearestExisting(target);
    if (!fs.statSync(existing).isDirectory()) return false;
    fs.accessSync(existing, fs.constants.W_OK);
    return true;
  } catch {
    return false;
  }
}

export function createReadiness({ db, config, runtime, now }) {
  return function check() {
    const checks = {};
    try {
      db.prepare('SELECT 1').get();
      checks.database = migrationStatus(db).upToDate ? 'ok' : 'migrations_pending';
    } catch {
      checks.database = 'unavailable';
    }
    checks.storage = writable(config.recordingsDir) ? 'ok' : 'unavailable';
    checks.lifecycle = runtime.draining ? 'draining' : 'ok';
    const ready = Object.values(checks).every((value) => value === 'ok');
    return { status: ready ? 'ready' : 'not_ready', ready, time: now(), checks };
  };
}
