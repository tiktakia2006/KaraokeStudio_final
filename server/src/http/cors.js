const METHODS = 'GET, HEAD, POST, PUT, PATCH, DELETE, OPTIONS';
const REQUEST_HEADERS = 'Authorization, Content-Type, If-None-Match, X-Request-Id';
const EXPOSED_HEADERS = 'ETag, Retry-After, X-Request-Id, X-RateLimit-Limit, X-RateLimit-Remaining';

export function createCors({ corsOrigins = [], corsMaxAgeSeconds = 600 } = {}) {
  const any = corsOrigins.includes('*');
  const allowed = new Set(corsOrigins.map((origin) => origin.toLowerCase()));
  const permits = (origin) => any || allowed.has(origin.toLowerCase());
  return {
    enabled: allowed.size > 0,
    permits,
    headersFor(origin) {
      if (!origin || !permits(origin)) return {};
      return {
        'Access-Control-Allow-Origin': any ? '*' : origin,
        'Access-Control-Expose-Headers': EXPOSED_HEADERS,
        Vary: 'Origin',
      };
    },
    preflightHeadersFor(origin) {
      if (!origin || !permits(origin)) return {};
      return {
        'Access-Control-Allow-Origin': any ? '*' : origin,
        'Access-Control-Allow-Methods': METHODS,
        'Access-Control-Allow-Headers': REQUEST_HEADERS,
        'Access-Control-Max-Age': String(corsMaxAgeSeconds),
        Vary: 'Origin',
      };
    },
  };
}
