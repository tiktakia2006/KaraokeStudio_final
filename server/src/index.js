import { assertValidConfig, loadConfig } from './config.js';
import { LogBuffer, createLogger } from './logger.js';
import { startService } from './server.js';

const config = loadConfig();
const logBuffer = new LogBuffer(config.logBufferSize);
const logger = createLogger(config.logLevel, undefined, logBuffer);

let warnings;
try {
  warnings = assertValidConfig(config, { production: process.env.NODE_ENV === 'production' });
} catch (error) {
  logger.error('invalid configuration', { problems: error.problems ?? [error.message] });
  process.exit(1);
}
for (const message of warnings) logger.warn('configuration', { message });

let service;
try {
  service = await startService({ config, logger, logBuffer });
} catch (error) {
  logger.error('server failed to start', { reason: error.message, code: error.code });
  process.exit(1);
}

let stopping = false;
function stop(reason, exitCode) {
  if (stopping) return;
  stopping = true;
  setTimeout(() => process.exit(1), config.shutdownGraceMs + 5000).unref();
  service.close(reason).then(
    () => process.exit(exitCode),
    (error) => {
      logger.error('shutdown failed', { stack: error.stack });
      process.exit(1);
    },
  );
}

process.on('SIGINT', () => stop('SIGINT', 0));
process.on('SIGTERM', () => stop('SIGTERM', 0));
process.on('uncaughtException', (error) => {
  logger.error('uncaught exception', { stack: error.stack });
  stop('uncaughtException', 1);
});
process.on('unhandledRejection', (reason) => {
  logger.error('unhandled rejection', { reason: String(reason?.stack ?? reason) });
  stop('unhandledRejection', 1);
});
