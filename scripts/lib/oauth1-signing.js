/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-2.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * You may redistribute it and/or modify it under version 2 of the License,
 * or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * OAuth 1.0a (RFC 5849) HMAC-SHA1 request signing for the live OAuth checks.
 *
 * These pure helpers used to be imported from oauth-rest-surfaces-playwright-checks.js, whose
 * module body asserts EXPECT_OAUTH_MODE when it is loaded. Keeping them here lets another check
 * sign requests without running that check's load-time configuration assertions.
 * oauth-rest-surfaces.test.js pins the signer to a published test vector.
 */
const crypto = require('node:crypto');

/** RFC 3986 percent-encoding, as OAuth 1.0a section 3.6 requires. */
function pct(value) {
  return encodeURIComponent(String(value))
    .replace(/[!'()*]/g, (c) => `%${c.charCodeAt(0).toString(16).toUpperCase()}`);
}

/**
 * The base string URI the server rebuilds (OAuth1SignatureVerifierImplementation):
 * lower-case scheme and host, default port dropped, path only.
 */
function signatureBaseUri(url) {
  const u = new URL(url);
  const scheme = u.protocol.replace(':', '').toLowerCase();
  const defaultPort = (scheme === 'https' && (u.port === '' || u.port === '443'))
    || (scheme === 'http' && (u.port === '' || u.port === '80'));
  return `${scheme}://${u.hostname.toLowerCase()}${defaultPort ? '' : `:${u.port}`}${u.pathname}`;
}

const UTF8_FATAL = new TextDecoder('utf-8', { fatal: true, ignoreBOM: true });

function hexDigit(code) {
  if (code >= 0x30 && code <= 0x39) return code - 0x30;
  if (code >= 0x41 && code <= 0x46) return code - 0x41 + 10;
  if (code >= 0x61 && code <= 0x66) return code - 0x61 + 10;
  return -1;
}

/**
 * Decodes percent-escaped UTF-8 byte runs while retaining literal '+' and non-hex '%' characters,
 * matching OAuth1SignatureVerifierImplementation.pctDecode (throwing TypeError on invalid UTF-8).
 */
function strictPctDecode(input) {
  const s = String(input);
  if (!s.includes('%')) return s;
  let out = '';
  for (let i = 0; i < s.length;) {
    if (s.charCodeAt(i) !== 0x25 || i + 2 >= s.length
        || hexDigit(s.charCodeAt(i + 1)) < 0 || hexDigit(s.charCodeAt(i + 2)) < 0) {
      out += s[i++];
      continue;
    }
    const bytes = [];
    while (i + 2 < s.length && s.charCodeAt(i) === 0x25) {
      const hi = hexDigit(s.charCodeAt(i + 1));
      const lo = hexDigit(s.charCodeAt(i + 2));
      if (hi < 0 || lo < 0) break;
      bytes.push((hi << 4) | lo);
      i += 3;
    }
    out += UTF8_FATAL.decode(Uint8Array.from(bytes));
  }
  return out;
}

/**
 * Parses the raw URL query string per RFC 5849 section 3.4.1.3.1, matching
 * OAuth1SignatureVerifierImplementation.pctDecode: percent-escapes are decoded as UTF-8 while a
 * literal '+' stays '+' (encoded as %2B in the signature base string, unlike URLSearchParams).
 * Any query parameter starting with 'oauth_' is ignored, matching server verification.
 */
function rawQueryParamEntries(url) {
  const rawSearch = new URL(url).search;
  const qs = rawSearch.startsWith('?') ? rawSearch.slice(1) : rawSearch;
  if (!qs) return [];
  const entries = [];
  for (const segment of qs.split('&')) {
    if (!segment) continue;
    const eq = segment.indexOf('=');
    const key = strictPctDecode(eq === -1 ? segment : segment.slice(0, eq));
    const value = eq === -1 ? '' : strictPctDecode(segment.slice(eq + 1));
    if (!key.startsWith('oauth_')) entries.push([key, value]);
  }
  return entries;
}

/**
 * Normalizes optional application/x-www-form-urlencoded body parameters (URLSearchParams, encoded
 * query string, iterable [key, value] pairs, or plain object) for RFC 5849 section 3.4.1.3.1,
 * excluding any 'oauth_*' keys and nullish values to match OAuth1SignatureVerifierImplementation.
 */
function formBodyParamEntries(formParams) {
  if (!formParams) return [];
  let source;
  if (formParams instanceof URLSearchParams) {
    source = [...formParams.entries()];
  } else if (typeof formParams === 'string') {
    source = [...new URLSearchParams(formParams).entries()];
  } else if (typeof formParams[Symbol.iterator] === 'function') {
    source = [...formParams];
  } else if (typeof formParams === 'object') {
    source = Object.entries(formParams);
  } else {
    return [];
  }
  const entries = [];
  for (const [k, rawValue] of source) {
    const key = String(k);
    if (key.startsWith('oauth_')) continue;
    const values = Array.isArray(rawValue) ? rawValue : [rawValue];
    for (const v of values) {
      if (v === undefined || v === null) continue;
      entries.push([key, String(v)]);
    }
  }
  return entries;
}

/**
 * The HMAC-SHA1 signature of a request (RFC 5849 section 3.4): the oauth_* header parameters
 * (excluding oauth_signature, realm, and nullish entries), raw URL query parameters, and optional
 * form-urlencoded body parameters, encoded and sorted by name then value.
 */
function oauthSignature({ method, url, oauthParams, consumerSecret, tokenSecret, formParams }) {
  const headerEntries = Object.entries(oauthParams || {}).filter(
    ([k, v]) => v !== undefined && v !== null && k !== 'oauth_signature' && k.toLowerCase() !== 'realm',
  );
  const params = [
    ...headerEntries,
    ...rawQueryParamEntries(url),
    ...formBodyParamEntries(formParams),
  ]
    .map(([k, v]) => [pct(k), pct(v)])
    .sort(([ak, av], [bk, bv]) => (ak === bk ? (av < bv ? -1 : av > bv ? 1 : 0) : (ak < bk ? -1 : 1)));
  const base = [
    method.toUpperCase(),
    pct(signatureBaseUri(url)),
    pct(params.map(([k, v]) => `${k}=${v}`).join('&')),
  ].join('&');
  const key = `${pct(consumerSecret)}&${pct(tokenSecret || '')}`;
  // HMAC-SHA1 is the only HMAC method OAuth 1.0a defines (RFC 5849 section 3.4.2) and the
  // only one OAuth1SignatureVerifierImplementation verifies; SHA-1 collisions do not apply to HMAC.
  // nosemgrep: javascript.node-stdlib.cryptography.crypto-weak-algorithm.crypto-weak-algorithm
  return crypto.createHmac('sha1', key).update(base).digest('base64');
}

/**
 * Builds an HMAC-SHA1 signed OAuth 1.0a Authorization header (RFC 5849) with a fresh
 * nonce and the current timestamp.
 */
function oauthHeader({
  method, url, consumerKey, consumerSecret, token, tokenSecret, extra = {}, formParams,
}) {
  const safeExtra = Object.fromEntries(
    Object.entries(extra || {}).filter(
      ([k, v]) => v !== undefined && v !== null && k !== 'oauth_signature' && k.toLowerCase() !== 'realm',
    ),
  );
  const oauth = {
    oauth_consumer_key: consumerKey,
    oauth_nonce: crypto.randomBytes(16).toString('hex'),
    oauth_signature_method: 'HMAC-SHA1',
    oauth_timestamp: String(Math.floor(Date.now() / 1000)),
    oauth_version: '1.0',
    ...(token ? { oauth_token: token } : {}),
    ...safeExtra,
  };
  const signature = oauthSignature({
    method, url, oauthParams: oauth, consumerSecret, tokenSecret, formParams,
  });
  return `OAuth ${Object.entries({ ...oauth, oauth_signature: signature })
    .map(([k, v]) => `${pct(k)}="${pct(v)}"`).join(', ')}`;
}

module.exports = { oauthHeader, oauthSignature, pct, signatureBaseUri, strictPctDecode };
