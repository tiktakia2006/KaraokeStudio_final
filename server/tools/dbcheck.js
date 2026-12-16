import fs from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';
import { DatabaseSync } from 'node:sqlite';
import { checkIntegrity, databaseInfo, migrationStatus, walFileSize } from '../src/db/database.js';

export function inspectDatabase(db, dbPath) {
  const info = databaseInfo(db);
  const tables = db
    .prepare("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name")
    .all()
    .map((row) => ({ name: row.name, rows: db.prepare(`SELECT COUNT(*) AS n FROM "${row.name}"`).get().n }));
  const indexes = db.prepare("SELECT COUNT(*) AS n FROM sqlite_master WHERE type = 'index' AND name NOT LIKE 'sqlite_%'").get().n;
  return {
    info,
    walBytes: walFileSize(dbPath),
    migrations: migrationStatus(db),
    integrity: checkIntegrity(db, { full: true }),
    tables,
    indexes,
  };
}

if (import.meta.url === pathToFileURL(process.argv[1] ?? '').href) {
  const dbPath = process.argv[2] ?? path.resolve('data', 'karaoke.db');
  if (!fs.existsSync(dbPath)) {
    console.error(`Файл бази не знайдено: ${dbPath}`);
    process.exit(2);
  }
  const db = new DatabaseSync(dbPath, { readOnly: true });
  db.exec('PRAGMA busy_timeout = 5000');
  const report = inspectDatabase(db, dbPath);
  db.close();
  console.log(`База: ${dbPath}`);
  console.log(`Журнал: ${report.info.journalMode}, сторінок: ${report.info.pageCount} x ${report.info.pageSize} Б, вільних: ${report.info.freePages}, WAL: ${report.walBytes} Б`);
  console.log(`Міграції: застосовано ${report.migrations.applied.length} з ${report.migrations.expected.length}${report.migrations.upToDate ? '' : `, очікують ${report.migrations.pending.join(', ')}`}`);
  console.log(`Індексів: ${report.indexes}`);
  for (const table of report.tables) console.log(`  ${table.name.padEnd(22)} ${table.rows}`);
  console.log(`Цілісність (${report.integrity.check}): ${report.integrity.ok ? 'ok' : report.integrity.messages.join('; ')}`);
  console.log(`Порушень зовнішніх ключів: ${report.integrity.foreignKeyViolations}`);
  process.exit(report.integrity.ok && report.migrations.upToDate ? 0 : 1);
}
