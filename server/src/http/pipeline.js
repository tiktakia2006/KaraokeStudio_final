import { randomUUID } from 'node:crypto';
import { readJsonBody, readRawBody } from './body.js';
import { bearerToken, clientAddress } from './clientAddress.js';
import { HttpError, badRequest, forbidden, overloaded, tooManyRequests, unauthorized } from './errors.js';
import { sendResult } from './send.js';

const BODY_METHODS = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);
const REQUEST_ID = /^[A-Za-z0-9._-]{8,64}$/;

export function allowHeader(methods) {
  const allowed = new Set(methods);
  if (allowed.has('GET')) allowed.add('HEAD');
  allowed.add('OPTIONS');
  return [...allowed].join(', ');
}

export function createPipeline({ router, services, config, limiter, metrics, logger, cors, runtime }) {
  function limitScope(route) {
    if (route.options.limit === 'auth') return { scope: 'auth', max: config.rateLimit.authMax };
    if (route.options.limit === 'integrations') return { scope: 'integrations', max: config.rateLimit.integrationsMax };
    return { scope: 'api', max: config.rateLimit.max };
  }

  function parseTarget(exchange) {
    try {
      exchange.url = new URL(exchange.req.url, 'http://localhost');
    } catch {
      throw badRequest('Некоректна адреса запиту');
    }
    exchange.pathname = exchange.url.pathname;
    exchange.lookupMethod = exchange.req.method === 'HEAD' ? 'GET' : exchange.req.method;
    return undefined;
  }

  function negotiateCors({ req, res }) {
    const origin = req.headers.origin;
    if (!cors.enabled || !origin) return undefined;
    for (const [name, value] of Object.entries(cors.headersFor(origin))) res.setHeader(name, value);
    if (req.method === 'OPTIONS' && req.headers['access-control-request-method']) {
      return { status: 204, headers: cors.preflightHeadersFor(origin) };
    }
    return undefined;
  }

  function matchRoute(exchange) {
    const { req, res } = exchange;
    let match;
    try {
      match = router.match(exchange.lookupMethod, exchange.pathname);
    } catch {
      throw badRequest('Некоректне кодування адреси');
    }
    if (!match.route) {
      if (match.allowed.length) {
        const allow = allowHeader(match.allowed);
        if (req.method === 'OPTIONS') return { status: 204, headers: { Allow: allow } };
        res.setHeader('Allow', allow);
        throw new HttpError(405, 'method_not_allowed', 'Метод не підтримується');
      }
      throw new HttpError(404, 'not_found', 'Маршрут не знайдено');
    }
    exchange.route = match.route;
    exchange.params = match.params;
    exchange.routeLabel = match.route.pattern;
    return undefined;
  }

  function shedLoad({ route }) {
    if (route.options.skipRateLimit || runtime.inflight <= config.maxInflight) return;
    runtime.requestShed();
    metrics.count('request_shed');
    throw overloaded();
  }

  function limitRate({ req, res, route }) {
    if (route.options.skipRateLimit) return;
    const { scope, max } = limitScope(route);
    const verdict = limiter.hit(`${scope}:${clientAddress(req, config)}`, max);
    res.setHeader('X-RateLimit-Limit', String(verdict.limit));
    res.setHeader('X-RateLimit-Remaining', String(verdict.remaining));
    if (!verdict.allowed) throw tooManyRequests(verdict.retryAfterSeconds);
  }

  function authenticate(exchange) {
    const { req, route } = exchange;
    exchange.bearer = bearerToken(req);
    exchange.user = null;
    if (!route.options.auth) return;
    exchange.user = exchange.bearer ? services.auth.authenticate(exchange.bearer) : null;
    if (route.options.auth !== 'optional' && !exchange.user) throw unauthorized();
    if (route.options.auth === 'admin' && exchange.user.role !== 'admin') throw forbidden();
  }

  async function readPayload(exchange) {
    const { req, route } = exchange;
    if (route.options.raw) {
      exchange.bodyConsumed = true;
      exchange.rawBody = await readRawBody(req, config.recordingMaxBytes);
    } else if (BODY_METHODS.has(req.method)) {
      exchange.bodyConsumed = true;
      exchange.body = await readJsonBody(req, config.maxBodyBytes);
    }
  }

  function invoke(exchange) {
    const { req, url, params, body, rawBody, user, bearer, requestId, route } = exchange;
    return route.handler({ req, url, query: url.searchParams, params, body, rawBody, user, bearer, requestId, config });
  }

  const stages = [parseTarget, negotiateCors, matchRoute, shedLoad, limitRate, authenticate, readPayload, invoke];

  function errorResult(error, requestId) {
    if (error instanceof HttpError) {
      const headers = {};
      if (error.retryAfterSeconds) headers['Retry-After'] = String(error.retryAfterSeconds);
      return {
        status: error.status,
        headers,
        body: { error: { code: error.code, message: error.message, details: error.details }, requestId },
      };
    }
    logger.error('unhandled error', { requestId, stack: error.stack });
    return {
      status: 500,
      headers: {},
      body: { error: { code: 'internal_error', message: 'Внутрішня помилка сервера' }, requestId },
    };
  }

  return async function handle(req, res) {
    const inbound = req.headers['x-request-id'];
    const exchange = {
      req,
      res,
      requestId: typeof inbound === 'string' && REQUEST_ID.test(inbound) ? inbound : randomUUID(),
      started: Date.now(),
      pathname: req.url,
      routeLabel: 'unmatched',
      bodyConsumed: false,
    };
    let status = 500;
    runtime.requestStarted();
    res.once('close', () => runtime.requestFinished());
    res.setHeader('X-Request-Id', exchange.requestId);
    try {
      let result;
      for (const stage of stages) {
        result = await stage(exchange);
        if (result) break;
      }
      status = result.status;
      if (runtime.draining) res.setHeader('Connection', 'close');
      sendResult(req, res, result);
    } catch (error) {
      const result = errorResult(error, exchange.requestId);
      status = result.status;
      const unread = !exchange.bodyConsumed && Number.parseInt(req.headers['content-length'] ?? '0', 10) > 0;
      if (status === 413 || unread || runtime.draining) res.setHeader('Connection', 'close');
      sendResult(req, res, result);
    } finally {
      const ms = Date.now() - exchange.started;
      metrics.observe({ method: req.method, route: exchange.routeLabel, status, ms });
      logger.info('request', {
        requestId: exchange.requestId,
        method: req.method,
        path: exchange.pathname,
        status,
        ms,
        ip: clientAddress(req, config),
      });
    }
  };
}
