import { createHash } from 'node:crypto';
import fs from 'node:fs';

const SECURITY_HEADERS = {
  'X-Content-Type-Options': 'nosniff',
  'Referrer-Policy': 'no-referrer',
  'X-Frame-Options': 'DENY',
  'Cache-Control': 'no-store',
};

const weak = (tag) => tag.trim().replace(/^W\//, '');

export function etagFor(payload) {
  return `W/"${createHash('sha1').update(payload).digest('base64url').slice(0, 22)}"`;
}

export function matchesEtag(header, etag) {
  if (!header) return false;
  if (header.trim() === '*') return true;
  return header.split(',').some((candidate) => weak(candidate) === weak(etag));
}

export function sendResult(req, res, result) {
  const head = req.method === 'HEAD';
  const headers = {
    'Content-Type': result.contentType ?? 'application/json; charset=utf-8',
    ...SECURITY_HEADERS,
    ...result.headers,
  };
  if (result.file) {
    headers['Content-Length'] = String(result.file.size);
    res.writeHead(result.status, headers);
    if (head) {
      res.end();
      return;
    }
    const stream = fs.createReadStream(result.file.path);
    stream.on('error', () => res.destroy());
    stream.pipe(res);
    return;
  }
  let status = result.status;
  let payload;
  if (status === 204) payload = '';
  else if (result.text !== undefined) payload = result.text;
  else payload = result.body === undefined ? '' : JSON.stringify(result.body);
  if (result.etag && status === 200) {
    const etag = etagFor(payload);
    headers.ETag = etag;
    headers['Cache-Control'] = 'private, max-age=0, must-revalidate';
    if (matchesEtag(req.headers['if-none-match'], etag)) {
      status = 304;
      payload = '';
    }
  }
  if (status === 204 || status === 304) delete headers['Content-Type'];
  else headers['Content-Length'] = String(Buffer.byteLength(payload));
  res.writeHead(status, headers);
  res.end(head ? undefined : payload);
}
