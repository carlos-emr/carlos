/* SPDX-License-Identifier: AGPL-3.0-or-later */
/* Copyright (c) 2026 CARLOS Contributors. AGPL-3.0-or-later. */
'use strict';
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');

/*
 * Every route a ModSecurity exclusion names must still be a route.
 *
 * WHY THIS IS A TEST. debian/assets/modsecurity/*.conf unhooks OWASP CRS rules for one
 * route at a time (`SecRule REQUEST_URI "@rx ^/carlos/eform/addEForm(?:[;?]|$)" ...`). The
 * anchor is deliberately exact, so renaming a page address leaves its exclusion pointing at a
 * URL nothing serves any more, and the renamed route then meets the full CRS rule set: the
 * save a clinician has done for years comes back as a bare WAF 403 on the packaged install,
 * while every unit test, the devcontainer (no WAF) and the application's own suite stay green.
 * Nothing but this comparison connects a conf file to the controllers, so this is where the
 * connection is pinned.
 *
 * WHAT COUNTS AS RESOLVED. The exclusion's route, as the front door would deliver it
 * (/carlos/<route>, the context path stripped), must be one of:
 *   - for `/ws` and `/ws/*`: a registered Spring MVC REST resource endpoint or
 *     a Spring MVC SOAP endpoint with an exact mapping in web.xml;
 *   - otherwise, the address of a page: a row of src/test/resources/mvc/page-routes.tsv, which
 *     PageRouteTableUnitTest keeps equal to the controllers; or
 *   - a <servlet-mapping> url-pattern in WEB-INF/web.xml, exact or `/prefix/*`.
 * <filter-mapping> patterns are deliberately NOT accepted. A filter rarely produces a response,
 * and web.xml maps most filters on the catch-all `/*`, which would make every string resolve.
 * The pages that a filter does answer are listed by name in FILTER_PAGES.
 *
 * REGEX ROUTES. A few exclusions name a family of URLs (`ws/rs/eform/(?:[0-9]+/)?json`). The
 * pattern is expanded into concrete routes: every alternation branch is its own route, and an
 * optional group (`?`, `*`) is omitted, so the REQUIRED form of the route is what must resolve.
 * A pattern shape the expander does not understand throws, rather than being skipped, so a
 * rewrite of a rule cannot silently drop it from the check.
 */

const ROOT = path.resolve(__dirname, '..');
const WAF_DIR = path.join(ROOT, 'debian', 'assets', 'modsecurity');
const WEB_XML = path.join(ROOT, 'src', 'main', 'webapp', 'WEB-INF', 'web.xml');

/** Pages that a filter answers itself; each must be an exact <filter-mapping> url-pattern in web.xml. */
const FILTER_PAGES = ['/smart/consent', '/oauth2/authorize', '/oauth2/token', '/oauth2/consent', '/mobile/v1/*'];

const { CONTEXT, TERMINATOR, exemptArguments, logicalLines, parseSecRule, wafRouteRules } = require('./lib/waf-exclusion-rules');
const { pageRoutes } = require('./lib/page-routes');

// ---------------------------------------------------------------------------------------------
// Route pattern -> concrete routes
// ---------------------------------------------------------------------------------------------

/** A single character that a bracket expression such as [0-9], [A-Za-z] or [^/] can match. */
function sampleOfClass(body) {
  if (body.startsWith('^')) return 'a';
  return body[0] === '\\' ? ({ d: '0', w: 'a', s: ' ' }[body[1]] || body[1]) : body[0];
}

function cross(left, right) {
  const out = [];
  for (const a of left) for (const b of right) out.push({ text: a.text + b.text, optional: a.optional || b.optional });
  return out;
}

/**
 * Expands the regex subset the exclusions use into the routes it stands for:
 * literals, escapes, [classes], (?:groups), alternation, and the ? * + {n} quantifiers.
 * Returns [{ text, optional }]; `optional` marks a route that includes an optional part.
 */
function expandRoutePattern(pattern, limit = 256) {
  let i = 0;
  function alternation() {
    const done = [];
    let sequence = [{ text: '', optional: false }];
    while (i < pattern.length && pattern[i] !== ')') {
      const c = pattern[i];
      if (c === '|') {
        done.push(...sequence);
        sequence = [{ text: '', optional: false }];
        i += 1;
        continue;
      }
      let atom;
      if (c === '(') {
        i += 1;
        if (pattern.startsWith('?:', i)) i += 2;
        else assert.notEqual(pattern[i], '?', `unsupported group construct in route pattern "${pattern}"`);
        atom = alternation();
        assert.equal(pattern[i], ')', `unbalanced group in route pattern "${pattern}"`);
        i += 1;
      } else if (c === '[') {
        const end = pattern.indexOf(']', i + 2);
        assert.ok(end > 0, `unterminated character class in route pattern "${pattern}"`);
        atom = [{ text: sampleOfClass(pattern.slice(i + 1, end)), optional: false }];
        i = end + 1;
      } else if (c === '\\') {
        atom = [{ text: ({ d: '0', w: 'a', s: ' ' }[pattern[i + 1]] || pattern[i + 1]), optional: false }];
        i += 2;
      } else if (c === '.') {
        atom = [{ text: 'a', optional: false }];
        i += 1;
      } else {
        atom = [{ text: c, optional: false }];
        i += 1;
      }
      const quantifier = pattern[i];
      if (quantifier === '?' || quantifier === '*') {
        atom = [{ text: '', optional: false }, ...atom.map((part) => ({ ...part, optional: true }))];
        i += 1;
      } else if (quantifier === '+') {
        i += 1;
      } else if (quantifier === '{') {
        const end = pattern.indexOf('}', i);
        const count = /^\{(\d+)(?:,\d*)?\}$/.exec(pattern.slice(i, end + 1));
        assert.ok(count, `unsupported quantifier in route pattern "${pattern}"`);
        atom = atom.map((part) => ({ ...part, text: part.text.repeat(Number(count[1])) }));
        i = end + 1;
      }
      sequence = cross(sequence, atom);
      assert.ok(sequence.length <= limit, `route pattern "${pattern}" expands to more than ${limit} routes`);
    }
    done.push(...sequence);
    return done;
  }
  const routes = alternation();
  assert.equal(i, pattern.length, `unbalanced ")" in route pattern "${pattern}"`);
  return routes;
}

// ---------------------------------------------------------------------------------------------
// The application's own routes
// ---------------------------------------------------------------------------------------------

function withoutXmlComments(xml) {
  let cursor = 0;
  let result = '';
  for (let start = xml.indexOf('<!--', cursor); start >= 0; start = xml.indexOf('<!--', cursor)) {
    const end = xml.indexOf('-->', start + 4);
    assert.ok(end >= 0, 'Unterminated XML comment in route catalogue');
    // Keep a token boundary: deleting a comment must not concatenate its neighbours into markup.
    result += xml.slice(cursor, start) + ' ';
    cursor = end + 3;
  }
  return result + xml.slice(cursor);
}

test('shouldPreserveTokenBoundaries_whenRemovingXmlComments', () => {
  assert.equal(withoutXmlComments('<!<!-- ignored -->-->'), '<! -->');
  assert.equal(withoutXmlComments('<action/><!-- hidden --><package/>'), '<action/> <package/>');
});

test('shouldThrow_whenXmlCommentIsUnterminated', () => {
  assert.throws(() => withoutXmlComments('<!-- <action name="not-live"/>'), /Unterminated XML comment/);
});

/**
 * Every page address as { path, controller }. An address with a `*` is kept as written and matched by
 * wildcardMatches().
 */
function pageAddresses() {
  return pageRoutes().map((route) => ({ path: route.address, methods: route.methods, controller: route.controller }));
}

/** Spring matches `*` against anything but a slash and `**` against anything, inside an address. */
function wildcardMatches(actionPath, candidate) {
  if (!actionPath.includes('*')) return actionPath === candidate;
  const source = actionPath.split('**').map((part) => part.split('*')
    .map((piece) => piece.replace(/[.+?^${}()|[\]\\]/g, '\\$&')).join('[^/]*')).join('.*');
  // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp -- the source is built from this repository's own exclusion route list with the regex metacharacters escaped earlier in this function
  return new RegExp(`^${source}$`).test(candidate);
}

/** The url-pattern of every <servlet-mapping> in web.xml. Filters, the `/*` catch-all and `*.ext` are not routes. */
function servletPatterns(file = WEB_XML, name) {
  const xml = withoutXmlComments(fs.readFileSync(file, 'utf8'));
  const patterns = [];
  for (const mapping of xml.matchAll(/<servlet-mapping>([\s\S]*?)<\/servlet-mapping>/g)) {
    if (name && /<servlet-name>\s*([^<\s]+)\s*<\/servlet-name>/.exec(mapping[1])?.[1] !== name) continue;
    for (const pattern of mapping[1].matchAll(/<url-pattern>\s*([^<\s]+)\s*<\/url-pattern>/g)) {
      if (pattern[1] === '/*' || pattern[1] === '/' || pattern[1].startsWith('*.')) continue;
      patterns.push(pattern[1]);
    }
  }
  return patterns;
}

/** FILTER_PAGES, after checking that web.xml still maps a filter on exactly that address. */
function filterPages(file = WEB_XML) {
  const mapped = [...withoutXmlComments(fs.readFileSync(file, 'utf8')).matchAll(/<filter-mapping>([\s\S]*?)<\/filter-mapping>/g)]
    .flatMap((mapping) => [...mapping[1].matchAll(/<url-pattern>\s*([^<\s]+)\s*<\/url-pattern>/g)].map((pattern) => pattern[1]));
  for (const page of FILTER_PAGES) assert.ok(mapped.includes(page), `web.xml maps no filter on ${page}`);
  return FILTER_PAGES;
}

function servletMatches(pattern, candidate) {
  if (pattern.endsWith('/*')) {
    const prefix = pattern.slice(0, -2);
    return candidate === prefix || candidate.startsWith(`${prefix}/`);
  }
  return pattern === candidate;
}

const JAVA_SRC_ROOT = path.join(ROOT, 'src', 'main', 'java');

function walkJavaFiles(dir, out = []) {
  if (!fs.existsSync(dir)) return out;
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) walkJavaFiles(full, out);
    else if (entry.isFile() && entry.name.endsWith('.java')) out.push(full);
  }
  return out;
}

function stripJavaComments(src) {
  let out = '';
  let i = 0;
  while (i < src.length) {
    if (src.startsWith('"""', i)) {
      out += '"""';
      i += 3;
      let closed = false;
      while (i < src.length) {
        if (src[i] === '\\' && i + 1 < src.length) {
          out += src[i] + src[i + 1];
          i += 2;
        } else if (src.startsWith('"""', i)) {
          out += '"""';
          i += 3;
          closed = true;
          break;
        } else {
          out += src[i];
          i += 1;
        }
      }
      assert.ok(closed, 'Unterminated Java text block in route catalogue');
    } else if (src[i] === '"' || src[i] === '\'') {
      const quote = src[i];
      out += quote;
      i += 1;
      let closed = false;
      while (i < src.length) {
        const c = src[i];
        out += c;
        i += 1;
        if (c === '\\' && i < src.length) {
          out += src[i];
          i += 1;
        } else if (c === quote) {
          closed = true;
          break;
        }
      }
      assert.ok(closed, 'Unterminated Java string or char literal in route catalogue');
    } else if (src[i] === '/' && src[i + 1] === '/') {
      i += 2;
      while (i < src.length && src[i] !== '\n') i += 1;
    } else if (src[i] === '/' && src[i + 1] === '*') {
      i += 2;
      out += ' ';
      let closed = false;
      while (i + 1 < src.length) {
        if (src[i] === '*' && src[i + 1] === '/') {
          i += 2;
          closed = true;
          break;
        }
        if (src[i] === '\n') out += '\n';
        i += 1;
      }
      assert.ok(closed, 'Unterminated Java block comment in route catalogue');
      out += ' ';
    } else {
      out += src[i];
      i += 1;
    }
  }
  return out;
}

function skipJavaLiteral(text, i) {
  if (text.startsWith('"""', i)) {
    let j = i + 3;
    while (j < text.length) {
      if (text[j] === '\\') j += 2;
      else if (text.startsWith('"""', j)) return j + 3;
      else j += 1;
    }
    return text.length;
  }
  if (text[i] === '"' || text[i] === '\'') {
    const q = text[i];
    let j = i + 1;
    while (j < text.length) {
      if (text[j] === '\\') j += 2;
      else if (text[j] === q) return j + 1;
      else j += 1;
    }
    return text.length;
  }
  return i;
}

function unescapeJavaStringLiteral(raw) {
  let out = '';
  for (let i = 0; i < raw.length; i += 1) {
    if (raw[i] !== '\\' || i + 1 >= raw.length) {
      out += raw[i];
      continue;
    }
    i += 1;
    const esc = raw[i];
    if (esc === 'n') out += '\n';
    else if (esc === 'r') out += '\r';
    else if (esc === 't') out += '\t';
    else if (esc === 'b') out += '\b';
    else if (esc === 'f') out += '\f';
    else if (esc === '\\' || esc === '"' || esc === '\'') out += esc;
    else if (esc === 'u' && /^[0-9a-fA-F]{4}$/.test(raw.slice(i + 1, i + 5))) {
      out += String.fromCharCode(parseInt(raw.slice(i + 1, i + 5), 16));
      i += 4;
    } else if (/[0-7]/.test(esc)) {
      let oct = esc;
      const maxLen = esc <= '3' ? 3 : 2;
      while (oct.length < maxLen && i + 1 < raw.length && /[0-7]/.test(raw[i + 1])) {
        i += 1;
        oct += raw[i];
      }
      out += String.fromCharCode(parseInt(oct, 8));
    } else {
      out += esc;
    }
  }
  return out;
}

function javaBeansDecapitalize(name) {
  if (!name) return name;
  if (name.length > 1 && /[A-Z]/.test(name[0]) && /[A-Z]/.test(name[1])) return name;
  return name[0].toLowerCase() + name.slice(1);
}

function jaxrsTemplateToRegex(template) {
  const normalized = template.replace(/^\/+|\/+$/g, '');
  if (!normalized) return '';
  let out = '';
  let i = 0;
  while (i < normalized.length) {
    if (normalized[i] === '{') {
      let depth = 1;
      i += 1;
      const start = i;
      while (i < normalized.length && depth > 0) {
        if (normalized[i] === '{') depth += 1;
        else if (normalized[i] === '}') depth -= 1;
        i += 1;
      }
      const inner = normalized.slice(start, i - 1);
      const colon = inner.indexOf(':');
      const custom = colon >= 0 ? inner.slice(colon + 1).trim() : '[^/]+';
      out += `(?:${custom})`;
    } else {
      out += normalized[i].replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
      i += 1;
    }
  }
  return out;
}

function splitJaxrsSegments(template) {
  const trimmed = template.replace(/^\/+|\/+$/g, '');
  if (!trimmed) return [];
  const segments = [];
  let start = 0;
  let depth = 0;
  for (let i = 0; i < trimmed.length; i += 1) {
    if (trimmed[i] === '{') depth += 1;
    else if (trimmed[i] === '}' && depth > 0) depth -= 1;
    else if (trimmed[i] === '/' && depth === 0) {
      if (i > start) segments.push(trimmed.slice(start, i));
      start = i + 1;
    }
  }
  if (start < trimmed.length) segments.push(trimmed.slice(start));
  return segments;
}

function parseHeaderTokens(header, stopAtMethodParams) {
  const annotations = [];
  let nonAnnotationText = '';
  let foundParams = false;
  let k = 0;
  while (k < header.length) {
    if (/\s/.test(header[k])) {
      nonAnnotationText += header[k];
      k += 1;
      continue;
    }
    if (header[k] === '@') {
      k += 1;
      const nameStart = k;
      while (k < header.length && /[A-Za-z0-9_.]/.test(header[k])) k += 1;
      const name = header.slice(nameStart, k);
      while (k < header.length && /\s/.test(header[k])) k += 1;
      let rawArgs = null;
      if (header[k] === '(') {
        const argsStart = k + 1;
        let depth = 1;
        k += 1;
        while (k < header.length && depth > 0) {
          const litEnd = skipJavaLiteral(header, k);
          if (litEnd > k) {
            k = litEnd;
            continue;
          }
          if (header[k] === '(') depth += 1;
          else if (header[k] === ')') depth -= 1;
          k += 1;
        }
        rawArgs = header.slice(argsStart, k - 1);
      }
      if (name) annotations.push({ name, rawArgs });
      nonAnnotationText += ' ';
      continue;
    }
    if (stopAtMethodParams && header[k] === '=') return null;
    if (stopAtMethodParams && header[k] === '(') {
      foundParams = true;
      break;
    }
    const litEnd = skipJavaLiteral(header, k);
    if (litEnd > k) {
      nonAnnotationText += ' ';
      k = litEnd;
    } else {
      nonAnnotationText += header[k];
      k += 1;
    }
  }
  return { annotations, nonAnnotationText, foundParams };
}

function splitTopLevelAnnotationArgs(rawArgs) {
  const parts = [];
  if (!rawArgs) return parts;
  let start = 0;
  let braceDepth = 0;
  let parenDepth = 0;
  let i = 0;
  while (i < rawArgs.length) {
    const litEnd = skipJavaLiteral(rawArgs, i);
    if (litEnd > i) {
      i = litEnd;
      continue;
    }
    const ch = rawArgs[i];
    if (ch === '{') braceDepth += 1;
    else if (ch === '}' && braceDepth > 0) braceDepth -= 1;
    else if (ch === '(') parenDepth += 1;
    else if (ch === ')' && parenDepth > 0) parenDepth -= 1;
    else if (ch === ',' && braceDepth === 0 && parenDepth === 0) {
      parts.push(rawArgs.slice(start, i));
      start = i + 1;
    }
    i += 1;
  }
  const tail = rawArgs.slice(start);
  if (tail.trim()) parts.push(tail);
  return parts;
}

function extractStringLiteralsExpression(expr, label) {
  const trimmed = (expr || '').trim();
  if (trimmed.startsWith('{') && trimmed.endsWith('}')) {
    const inner = trimmed.slice(1, -1).trim();
    if (!inner) return [''];
    return splitTopLevelAnnotationArgs(inner).map((item) => {
      const m = /^"((?:\\.|[^"\\])*)"$/.exec(item.trim());
      assert.ok(m, `Unsupported ${label} array element in route catalogue: (${item.trim()})`);
      return unescapeJavaStringLiteral(m[1]);
    });
  }
  const m = /^"((?:\\.|[^"\\])*)"$/.exec(trimmed);
  assert.ok(m, `Unsupported ${label} expression in route catalogue: (${trimmed})`);
  return [unescapeJavaStringLiteral(m[1])];
}

function extractMappingPathsFromArgs(rawArgs, label) {
  if (rawArgs === null || rawArgs === undefined || rawArgs.trim() === '') return [''];
  for (const part of splitTopLevelAnnotationArgs(rawArgs)) {
    const trimmed = part.trim();
    if (!trimmed) continue;
    const named = /^([A-Za-z_][A-Za-z0-9_]*)\s*=\s*([\s\S]+)$/.exec(trimmed);
    if (named) {
      if (named[1] === 'value' || named[1] === 'path') {
        return extractStringLiteralsExpression(named[2], label);
      }
      continue;
    }
    return extractStringLiteralsExpression(trimmed, label);
  }
  return [''];
}

function extractRequestMappingMethods(rawArgs) {
  if (!rawArgs) return [];
  for (const part of splitTopLevelAnnotationArgs(rawArgs)) {
    const named = /^method\s*=\s*([\s\S]+)$/.exec(part.trim());
    if (!named) continue;
    const methods = [];
    for (const m of named[1].matchAll(/(?:org\.springframework\.web\.bind\.annotation\.)?RequestMethod\.(GET|POST|PUT|DELETE|HEAD|OPTIONS|PATCH)\b/g)) {
      methods.push(m[1]);
    }
    return methods;
  }
  return [];
}

const SPRING_SHORTCUT_METHODS = new Map([
  ['GetMapping', 'GET'],
  ['PostMapping', 'POST'],
  ['PutMapping', 'PUT'],
  ['DeleteMapping', 'DELETE'],
  ['PatchMapping', 'PATCH'],
]);

function simpleAnnotationName(name) {
  const dot = name.lastIndexOf('.');
  return dot >= 0 ? name.slice(dot + 1) : name;
}

function isSpringMappingAnnotation(name) {
  return /^(?:org\.springframework\.web\.bind\.annotation\.)?(?:RequestMapping|GetMapping|PostMapping|PutMapping|DeleteMapping|PatchMapping)$/.test(name);
}

function extractClassPathsFromAnnotations(annotations) {
  const reqMap = annotations.find((a) => /^(?:org\.springframework\.web\.bind\.annotation\.)?RequestMapping$/.test(a.name));
  if (!reqMap) return null;
  return extractMappingPathsFromArgs(reqMap.rawArgs, '@RequestMapping');
}

function extractPathAnnotation(text) {
  const parsed = parseHeaderTokens(text, false);
  if (!parsed) return null;
  const mapping = parsed.annotations.find((a) => isSpringMappingAnnotation(a.name));
  if (!mapping) return null;
  return extractMappingPathsFromArgs(mapping.rawArgs, `@${simpleAnnotationName(mapping.name)}`)[0];
}

function parseJavaTopLevelUnit(commentStrippedSrc) {
  let packageName = null;
  let i = 0;
  while (i < commentStrippedSrc.length) {
    while (i < commentStrippedSrc.length && /\s/.test(commentStrippedSrc[i])) i += 1;
    if (i >= commentStrippedSrc.length) break;
    const stmtStart = i;
    let parenDepth = 0;
    while (i < commentStrippedSrc.length) {
      const litEnd = skipJavaLiteral(commentStrippedSrc, i);
      if (litEnd > i) {
        i = litEnd;
        continue;
      }
      const ch = commentStrippedSrc[i];
      if (ch === '(') parenDepth += 1;
      else if (ch === ')' && parenDepth > 0) parenDepth -= 1;
      else if (parenDepth === 0 && (ch === ';' || ch === '{')) break;
      i += 1;
    }
    const header = commentStrippedSrc.slice(stmtStart, i);
    if (commentStrippedSrc[i] === ';') {
      const pkg = /^\s*package\s+([A-Za-z0-9_.]+)\s*$/.exec(header);
      if (pkg) packageName = pkg[1];
      i += 1;
      continue;
    }
    if (commentStrippedSrc[i] === '{') {
      const parsed = parseHeaderTokens(header, false);
      const cls = parsed ? /\bclass\s+(\w+)\b/.exec(parsed.nonAnnotationText) : null;
      if (cls) {
        return {
          packageName,
          className: cls[1],
          classAnnotations: parsed.annotations,
          classBodyFromOpenBrace: commentStrippedSrc.slice(i),
        };
      }
      let braceDepth = 1;
      i += 1;
      while (i < commentStrippedSrc.length && braceDepth > 0) {
        const litEnd = skipJavaLiteral(commentStrippedSrc, i);
        if (litEnd > i) {
          i = litEnd;
          continue;
        }
        if (commentStrippedSrc[i] === '{') braceDepth += 1;
        else if (commentStrippedSrc[i] === '}') braceDepth -= 1;
        i += 1;
      }
    }
  }
  return null;
}

function parseMemberMethodAnnotations(header) {
  const parsed = parseHeaderTokens(header, true);
  if (!parsed || !parsed.foundParams || !parsed.annotations.length) return null;
  if (/\b(?:class|interface|enum|record)\b/.test(parsed.nonAnnotationText)) return null;
  if (!/\bpublic\b/.test(parsed.nonAnnotationText) || /\b(?:static|abstract)\b/.test(parsed.nonAnnotationText)) return null;
  let cleaned = parsed.nonAnnotationText;
  while (/<[^<>]*>/.test(cleaned)) cleaned = cleaned.replace(/<[^<>]*>/g, ' ');
  cleaned = cleaned
    .replace(/\[\s*\]/g, ' ')
    .replace(/\b(?:public|protected|private|final|synchronized|static|abstract|strictfp|native|default)\b/g, ' ');
  const tokens = cleaned.trim().split(/\s+/).filter(Boolean);
  return tokens.length >= 2 ? parsed.annotations : null;
}

function extractAnnotatedPublicMethods(classDeclAndBody) {
  const results = [];
  let openBrace = 0;
  while (openBrace < classDeclAndBody.length && classDeclAndBody[openBrace] !== '{') {
    const litEnd = skipJavaLiteral(classDeclAndBody, openBrace);
    openBrace = litEnd > openBrace ? litEnd : openBrace + 1;
  }
  if (openBrace >= classDeclAndBody.length) return results;
  let i = openBrace + 1;
  while (i < classDeclAndBody.length) {
    while (i < classDeclAndBody.length && /\s/.test(classDeclAndBody[i])) i += 1;
    if (i >= classDeclAndBody.length || classDeclAndBody[i] === '}') break;
    const memberStart = i;
    let parenDepth = 0;
    while (i < classDeclAndBody.length) {
      const litEnd = skipJavaLiteral(classDeclAndBody, i);
      if (litEnd > i) {
        i = litEnd;
        continue;
      }
      const ch = classDeclAndBody[i];
      if (ch === '(') parenDepth += 1;
      else if (ch === ')' && parenDepth > 0) parenDepth -= 1;
      else if (parenDepth === 0 && (ch === ';' || ch === '{' || ch === '}')) break;
      i += 1;
    }
    const header = classDeclAndBody.slice(memberStart, i);
    const methodAnnotations = parseMemberMethodAnnotations(header);
    if (methodAnnotations !== null) results.push(methodAnnotations);
    if (i < classDeclAndBody.length && classDeclAndBody[i] === ';') {
      i += 1;
    } else if (i < classDeclAndBody.length && classDeclAndBody[i] === '{') {
      let braceDepth = 1;
      i += 1;
      while (i < classDeclAndBody.length && braceDepth > 0) {
        const litEnd = skipJavaLiteral(classDeclAndBody, i);
        if (litEnd > i) {
          i = litEnd;
          continue;
        }
        if (classDeclAndBody[i] === '{') braceDepth += 1;
        else if (classDeclAndBody[i] === '}') braceDepth -= 1;
        i += 1;
      }
    } else {
      break;
    }
  }
  return results;
}

function extractSpringComponentBeanId(classAnnotations, className) {
  const comp = classAnnotations.find((a) => /^(?:org\.springframework\.stereotype\.)?(?:Component|Service)$/.test(a.name));
  if (!comp) return null;
  if (comp.rawArgs === null || comp.rawArgs.trim() === '') return javaBeansDecapitalize(className);
  const m = /^\s*(?:value\s*=\s*)?"((?:\\.|[^"\\])*)"\s*$/.exec(comp.rawArgs);
  return m ? unescapeJavaStringLiteral(m[1]) : javaBeansDecapitalize(className);
}

function registeredServiceRoutes() {
  const resourcesDir = path.join(ROOT, 'src', 'main', 'resources');
  const xmlFiles = ['spring_ws.xml', 'applicationContextREST.xml'].map((f) => ({
    file: f,
    xml: withoutXmlComments(fs.readFileSync(path.join(resourcesDir, f), 'utf8')),
  }));
  const xmlBeanClassById = new Map();
  const jaxwsPaths = new Set();
  const restServlets = new Map();
  const web = withoutXmlComments(fs.readFileSync(WEB_XML, 'utf8'));
  for (const servlet of web.matchAll(/<servlet>([\s\S]*?)<\/servlet>/g)) {
    const name = /<servlet-name>\s*([^<\s]+)\s*<\/servlet-name>/.exec(servlet[1])?.[1];
    const cls = /<servlet-class>\s*([^<\s]+)\s*<\/servlet-class>/.exec(servlet[1])?.[1];
    if (!name) continue;
    if (cls === 'io.github.carlos_emr.carlos.webserv.SoapServlet') {
      for (const route of servletPatterns(WEB_XML, name)) {
        assert.match(route, /^\/ws\/\w+Service\/?$/);
        const contract = route.split('/')[2];
        assert.ok(fs.existsSync(path.join(resourcesDir, 'wsdl', 'published', contract + '.wsdl')),
          'Missing published SOAP contract for ' + route);
        jaxwsPaths.add(route);
      }
    }
    if (cls === 'io.github.carlos_emr.carlos.webserv.rest.RestServlet') {
      const routes = servletPatterns(WEB_XML, name);
      assert.equal(routes.length, 1);
      assert.match(routes[0], /^\/ws\/\w+\/\*$/);
      restServlets.set(name, routes[0].slice(0, -2));
    }
  }
  const scannedPackages = new Set([
    'io.github.carlos_emr.carlos.webserv',
    'io.github.carlos_emr.carlos.login',
  ]);
  for (const { xml } of xmlFiles) {
    for (const scan of xml.matchAll(/<context:component-scan\b[^>]*\bbase-package\s*=\s*"([^"]+)"/g)) {
      for (const pkg of scan[1].split(/[,\s;]+/).filter(Boolean)) scannedPackages.add(pkg);
    }
    for (const bean of xml.matchAll(/<bean\b([^>]*)\/?>/g)) {
      const idMatch = /\bid\s*=\s*"([^"]+)"/.exec(bean[1]) || /\bname\s*=\s*"([^"]+)"/.exec(bean[1]);
      const clsMatch = /\bclass\s*=\s*"([^"]+)"/.exec(bean[1]);
      if (idMatch && clsMatch) xmlBeanClassById.set(idMatch[1], clsMatch[1]);
    }
  }
  const componentClassById = new Map();
  const visitedFiles = new Set();
  for (const pkgName of scannedPackages) {
    for (const file of walkJavaFiles(path.join(JAVA_SRC_ROOT, ...pkgName.split('.')))) {
      if (visitedFiles.has(file)) continue;
      visitedFiles.add(file);
      const unit = parseJavaTopLevelUnit(stripJavaComments(fs.readFileSync(file, 'utf8')));
      if (!unit || !unit.packageName) continue;
      const beanId = extractSpringComponentBeanId(unit.classAnnotations, unit.className);
      if (beanId) componentClassById.set(beanId, `${unit.packageName}.${unit.className}`);
    }
  }
  const busesByFqcn = new Map();
  const addBus = (fqcn, bus) => {
    if (!busesByFqcn.has(fqcn)) busesByFqcn.set(fqcn, new Set());
    busesByFqcn.get(fqcn).add(bus);
  };
  for (const { file, xml } of xmlFiles) {
    // Each RestApplication has its list of resource beans as the first constructor argument.
    for (const srv of xml.matchAll(/<bean\b([^>]*)>\s*<constructor-arg\b[^>]*\bname\s*=\s*"resources"[^>]*>([\s\S]*?)<\/constructor-arg>/g)) {
      if (!/\bclass\s*=\s*"io\.github\.carlos_emr\.carlos\.webserv\.rest\.RestApplication"/.test(srv[1])) continue;
      const id = /\bid\s*=\s*"([^"]+)"/.exec(srv[1])?.[1];
      const bus = restServlets.get(id);
      assert.ok(bus, file + ': missing matching servlet for RestApplication ' + id);
      for (const bean of srv[2].matchAll(/<bean\b[^>]*\bclass\s*=\s*"([^"]+)"/g)) addBus(bean[1], bus);
      for (const ref of srv[2].matchAll(/<ref\b[^>]*\bbean\s*=\s*"([^"]+)"/g)) {
        const resolved = xmlBeanClassById.get(ref[1]) || componentClassById.get(ref[1]);
        assert.ok(resolved, `${file}: unresolved REST resource ref bean="${ref[1]}"`);
        addBus(resolved, bus);
      }
    }
  }
  return { busesByFqcn, jaxwsPaths };
}

function extractJaxrsRoutesFromJavaSource(rawSource, buses, relativeFile) {
  const routes = [];
  const unit = parseJavaTopLevelUnit(stripJavaComments(rawSource));
  assert.ok(unit, `No class declaration found in REST service file ${relativeFile}`);
  const rawClassPaths = extractClassPathsFromAnnotations(unit.classAnnotations);
  const classPaths = rawClassPaths === null
    ? ['']
    : rawClassPaths.map((p) => p.replace(/^\/+|\/+$/g, ''));
  for (const annotations of extractAnnotatedPublicMethods(unit.classBodyFromOpenBrace)) {
    const mapping = annotations.find((a) => isSpringMappingAnnotation(a.name));
    if (!mapping) continue;
    const shortName = simpleAnnotationName(mapping.name);
    const shortcut = SPRING_SHORTCUT_METHODS.get(shortName);
    const methods = shortcut ? [shortcut] : extractRequestMappingMethods(mapping.rawArgs);
    if (!methods.length) continue;
    const methodPaths = extractMappingPathsFromArgs(mapping.rawArgs, `@${shortName}`);
    for (const rawMethodPath of methodPaths) {
      if (!rawMethodPath && rawClassPaths === null) continue;
      const cleanMethod = rawMethodPath.replace(/^\/+|\/+$/g, '');
      for (const classPath of classPaths) {
        const joined = [classPath, cleanMethod].filter(Boolean).join('/');
        const templateRegex = jaxrsTemplateToRegex(joined);
        const routeSegments = splitJaxrsSegments(joined);
        for (const method of methods) {
          for (const bus of buses) {
            const busSegments = bus.replace(/^\/+|\/+$/g, '').split('/').filter(Boolean);
            const allSegments = [...busSegments, ...routeSegments];
            const prefixPatterns = [];
            for (let k = 1; k <= allSegments.length; k += 1) {
              const prefixRegex = allSegments.slice(0, k).map(jaxrsTemplateToRegex).join('/');
              // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp -- built from repository Spring WebMVC mapping literals with literal metacharacters escaped in jaxrsTemplateToRegex
              prefixPatterns.push(new RegExp(`^/${prefixRegex}$`));
            }
            const fullRoute = joined ? `${bus}/${joined}` : bus;
            routes.push({
              // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp -- built from repository Spring WebMVC mapping literals with literal metacharacters escaped in jaxrsTemplateToRegex
              pattern: new RegExp(`^${bus}${templateRegex ? `/${templateRegex}` : ''}$`),
              method, prefixPatterns,
              via: `${fullRoute} (${relativeFile})`,
            });
          }
        }
      }
    }
  }
  return routes;
}

/** Concrete JAX-RS route regexes exposed on /ws/rs, /ws/services, and /ws/oauth. */
function jaxrsRoutes(busesByFqcn = registeredServiceRoutes().busesByFqcn) {
  const routes = [];
  for (const [fqcn, busSet] of busesByFqcn.entries()) {
    const buses = [...busSet];
    if (!buses.length) continue;
    const file = `${path.join(JAVA_SRC_ROOT, ...fqcn.split('.'))}.java`;
    assert.ok(fs.existsSync(file), `Registered JAX-RS serviceBean class not found on disk: ${fqcn} (${file})`);
    routes.push(...extractJaxrsRoutesFromJavaSource(fs.readFileSync(file, 'utf8'), buses, path.relative(ROOT, file)));
  }
  return routes;
}

/** Where a candidate route (e.g. /eform/addEForm) is served, or null. */
function resolveRoute(candidate, { pages = [], servlets = [], jaxrs = [], jaxws = new Set() }, method) {
  if (candidate === '/ws' || candidate.startsWith('/ws/')) {
    const endpoint = jaxrs.find((entry) => (!method || entry.method === method) && entry.pattern.test(candidate));
    if (endpoint) return { kind: 'jax-rs endpoint', via: endpoint.via };
    if (!method && jaxws.has(candidate)) return { kind: 'jax-ws endpoint', via: `${candidate} (web.xml)` };
    return null;
  }
  // A page that is still shown at an address whose saving has moved away does not count: a rule for POST needs
  // a handler for POST, or the text that people type meets the full CRS rule set at its new address.
  const page = pages.find((entry) => wildcardMatches(entry.path, candidate) && (!method || !entry.methods || entry.methods.includes(method)));
  if (page) return { kind: 'page', via: `${page.path} (${page.controller})` };
  const servlet = servlets.find((pattern) => servletMatches(pattern, candidate));
  if (servlet) return { kind: 'servlet mapping', via: `${servlet} (web.xml)` };
  return null;
}

/** Prefix rules resolve when anything is served at or beneath them. */
function resolvePrefix(prefix, { pages = [], servlets = [], jaxrs = [], jaxws = new Set() }) {
  const base = `/${prefix.replace(/\/$/, '')}`;
  if (base === '/ws' || base.startsWith('/ws/')) {
    const rsUnder = jaxrs.find((entry) => entry.prefixPatterns.some((re) => re.test(base)));
    if (rsUnder) return { kind: 'jax-rs endpoint', via: rsUnder.via };
    const wsUnder = [...jaxws].find((soap) => soap === base || soap.startsWith(`${base}/`));
    return wsUnder ? { kind: 'jax-ws endpoint', via: `${wsUnder} (web.xml)` } : null;
  }
  const under = pages.find((entry) => entry.path === base || entry.path.startsWith(`${base}/`));
  if (under) return { kind: 'page', via: `${under.path} (${under.controller})` };
  const servlet = servlets.find((pattern) => servletMatches(pattern, base) || pattern.startsWith(`${base}/`));
  return servlet ? { kind: 'servlet mapping', via: `${servlet} (web.xml)` } : null;
}

/** Splits a top-level `(?:a|b|...)` group into its top-level branches, respecting nested parens. */
function splitTopLevelAlternation(route) {
  if (!route.startsWith('(?:') || !route.endsWith(')')) return null;
  const inner = route.slice(3, -1);
  const branches = [];
  let depth = 0;
  let start = 0;
  for (let i = 0; i < inner.length; i += 1) {
    const c = inner[i];
    if (c === '\\') {
      i += 1;
      continue;
    }
    if (c === '(') depth += 1;
    else if (c === ')') {
      depth -= 1;
      if (depth < 0) return null;
    } else if (c === '|' && depth === 0) {
      branches.push(inner.slice(start, i));
      start = i + 1;
    }
  }
  if (depth !== 0) return null;
  branches.push(inner.slice(start));
  return branches;
}

/**
 * Checks every rule; returns one message per route that nothing serves, naming the rule id, the
 * file and line, the pattern and the route tried.
 */
function unresolvedRoutes(rules, routes) {
  const problems = [];
  for (const rule of rules) {
    const where = `WAF rule ${rule.id} (${rule.file}:${rule.line})`;
    if (rule.shape === 'prefix') {
      const branches = splitTopLevelAlternation(rule.route);
      if (branches) {
        for (const branch of branches) {
          if (branch.endsWith(TERMINATOR)) {
            const exact = branch.slice(0, -TERMINATOR.length);
            if (!resolvesRuleRoute(rule, exact, routes)) {
              problems.push(`${where}: route /carlos/${exact} (from "${rule.route}") is neither a page, `
                + 'a JAX-RS/JAX-WS endpoint, nor a servlet mapping; the exclusion no longer protects anything');
            }
          } else if (!resolvePrefix(branch, routes)) {
            problems.push(`${where}: prefix /carlos/${branch} (from "${rule.route}") has no page, JAX-RS/JAX-WS endpoint, or servlet mapping beneath it`);
          }
        }
        continue;
      }
      if (!resolvePrefix(rule.route, routes)) {
        problems.push(`${where}: prefix /carlos/${rule.route} has no page, JAX-RS/JAX-WS endpoint, or servlet mapping beneath it`);
      }
      continue;
    }
    for (const candidate of expandRoutePattern(rule.route).filter((route) => !route.optional)) {
      if (!resolvesRuleRoute(rule, candidate.text, routes)) {
        const page = resolveRoute(`/${candidate.text}`, routes);
        problems.push(page?.kind === 'page'
          ? `${where}: /carlos/${candidate.text} does not answer ${rule.methods.join(' or ')} any more; name the address `
            + 'that the operation has now, and leave this one only if it still takes the text'
          : `${where}: route /carlos/${candidate.text} (from "${rule.route}") is neither a page, `
            + 'a JAX-RS/JAX-WS endpoint, nor a servlet mapping; the exclusion no longer protects anything');
      }
    }
  }
  return problems;
}

function allRules() {
  return fs.readdirSync(WAF_DIR).filter((name) => name.endsWith('.conf')).sort()
    .flatMap((name) => {
      const file = path.join(WAF_DIR, name);
      const rules = wafRouteRules(file);
      // Only the two files of exclusions ask for a method; the others keep records or answers apart.
      if (!/^REQUEST-90\d-/.test(name)) return rules;
      const policy = exemptArguments(file);
      for (const rule of rules) {
        const chain = policy.get(rule.id);
        if (chain?.hasMethodLink) rule.methods = [...chain.methods];
      }
      return rules;
    });
}

function resolvesRuleRoute(rule, candidate, routes) {
  // A single policy can cover both the create and update paths, each with its own verb.
  return (rule.methods ?? [undefined]).some((method) => resolveRoute(`/${candidate}`, routes, method));
}

function loadedRoutes() {
  const topology = registeredServiceRoutes();
  return {
    pages: pageAddresses(),
    servlets: [...servletPatterns(), ...filterPages()],
    jaxrs: jaxrsRoutes(topology.busesByFqcn),
    jaxws: topology.jaxwsPaths,
  };
}

// ---------------------------------------------------------------------------------------------
// Forms with several buttons
// ---------------------------------------------------------------------------------------------

const PAGES_DIR = path.join(ROOT, 'src', 'main', 'webapp', 'WEB-INF', 'jsp');

/**
 * Addresses that a script sets and that cannot be read off the page, or not for which form, read by hand: page -> value.
 * Each must lead where the fields of the form have their exclusions.
 */
const ADDRESSES_READ_BY_HAND = new Map([
  // Back to the page that opened the search: an appointment, a tickler or a new patient.
  ['demographic/demographicsearch2apptresults.jsp', ['"<carlos:encode value=\'<%= originalpage %>\' context="javaScript"/>"']],
  // checkForm gets the address from the button: the seven operations of RequestConsultation, which one rule (1099) names together.
  ['encounter/oscarConsultationRequest/ConsultationFormRequest.jsp', ['address']],
  ['form/formlabreq07.jsp', ['"${formAction}"']], // <c:url value="form/SaveFormAndPrint">
  // acknowledgeForm_<segment>: comment (rule 1120) and label (1160).
  ['lab/CA/ALL/labDisplay.jsp', ['"lab/CA/ALL/PrintPDF"']],
  ['lab/CA/ALL/labDisplayAjax.jsp', ['"<%=request.getContextPath()%>/lab/CA/ALL/PrintPDF"']],
  // RxStashForm sends the number of a card and its version, to editStashCard or deleteStashCard.
  ['rx/WriteScript.jsp', ['"${carlos:forJavaScript(ctx)}/rx/" + operation']],
  // The address of serviceform itself.
  ['tickler/ticklerAdd.jsp', ['"<%= request.getContextPath() %>/tickler/DbTicklerAdd?writeToEncounter=true"',
    '"<%= request.getContextPath() %>/tickler/DbTicklerAdd"']],
]);

/** Whether the value is a variable that never holds anything but the form's own address, or nothing yet. */
function putsBack(text, value) {
  if (!/^\w+$/.test(value)) return false;
  const held = [...text.matchAll(/(?:^|[;{}(,]|\b(?:var|let|const)\b)[ \t]*(\w+)[ \t]*=(?!=)[ \t]*([^;\n]*)/gm)]
    .filter((found) => found[1] === value).map((found) => found[2].trim());
  return held.length > 0 && held.every((address) => /^(?:""|''|[\w.$[\]()"']+\.action)$/.test(address));
}

/**
 * What a page sends by POST: { forms: [{ fields, targets: Map(address -> line) }], unread: [{ line, value }] }.
 *
 * An address counts if the page writes it out: in `action`, in the `formaction` of a button, or in a script of the page as
 * `….action = '…'`, there for the form that the script names by number or name, or for the only form of the page. A script
 * address that cannot be read, or not for which form, is unread. Not seen are an address of a tag that an expression
 * chooses, scripts in files of their own, and requests without a form.
 */
function postedForms(source) {
  // Comments and expressions become blanks: an address then begins with its slash, and no quote or ">" in them misleads.
  const text = source.replace(/<%--[\s\S]*?--%>|<%[\s\S]*?%>|\$\{[^}]*\}|^[ \t]*\/\/.*$/gm, (part) => part.replace(/[^\n]/g, ' '));
  const line = (index) => text.slice(0, index).split('\n').length;
  const attributes = (from, to) => [...text.slice(from, to).matchAll(/\s(action|formaction|method|name|id)\s*=\s*(?:"([^"]*)"|'([^']*)')/gi)]
    .map((found) => ({ name: found[1].toLowerCase(), value: (found[2] ?? found[3]).trim(), index: from + found.index }));
  const tags = [...text.matchAll(/<form\b(?:"[^"]*"|'[^']*'|[^"'>])*>/gi)].map((tag, number) => {
    const inside = tag.index + tag[0].length;
    const end = text.toLowerCase().indexOf('</form', inside);
    const own = attributes(tag.index, inside);
    return { own, rest: attributes(inside, end < 0 ? text.length : end),
      names: [String(number), ...own.filter(({ name }) => name === 'name' || name === 'id').map(({ value }) => value)] };
  });
  const unread = [...text.matchAll(/(?:(?:setAttribute|attr|prop)\(\s*["']action["']\s*,|\[\s*["']action["']\s*\]\s*=(?!=)|\.formAction\s*=(?!=))[^\n]*/g)]
    .map((found) => ({ index: found.index, length: found[0].length }));
  const scripted = [];
  for (const found of text.matchAll(/(?:[[(]\s*['"]?(\w+)['"]?\s*[\])]|\b(\w+))?\.action[ \t]*=(?!=)[ \t]*([^;\n]*)/g)) {
    const value = found[3].trim();
    const form = found[1] ?? found[2];
    const address = /^(["'])\s*(?:\/\s+)?\/?([A-Za-z][\w./]*)(?:[?;]|\1\s*(?:$|["}]))/.exec(value)?.[2];
    if (address && (tags.length === 1 || tags.some(({ names }) => names.includes(form)))) {
      scripted.push({ form, value: `/${address}`, index: found.index });
    } else if (!putsBack(text, value)) {
      unread.push({ index: found.index + found[0].length - found[3].length, length: found[3].length });
    }
  }
  const scriptFormClass = /^\s*String\s+formClass\s*=\s*"([^"]+)"/m.exec(source)?.[1] ?? null;
  const forms = tags.filter(({ own }) => own.find(({ name }) => name === 'method')?.value.toLowerCase() === 'post').map(({ own, rest, names }) => {
    const targets = new Map();
    for (const { value, index } of [...own.filter(({ name }) => name === 'action'), ...rest.filter(({ name }) => name === 'formaction'),
      ...scripted.filter(({ form }) => tags.length === 1 || names.includes(form))]) {
      const address = /^\/[A-Za-z][\w./]*/.exec(value)?.[0];
      if (address && !targets.has(address)) targets.set(address, line(index));
    }
    const formClassAttr = /<input\b[^>]*\bname\s*=\s*["']form_class["'][^>]*\bvalue\s*=\s*(?:"([^"]*)"|'([^']*)')/i.exec(text);
    const literalFormClass = (formClassAttr?.[1] ?? formClassAttr?.[2] ?? '').trim();
    const formClass = literalFormClass || scriptFormClass;
    return { targets, fields: new Set(rest.filter(({ name }) => name === 'name').map(({ value }) => value)), formClass };
  });
  return { forms, unread: unread.map(({ index, length }) => ({ line: line(index), value: source.slice(index, index + length).trim() })) };
}

/** Address -> field -> [{ formClass, groups }] for groups of rules that do not read the field there on POST. */
function exemptFieldsByAddress(policies) {
  const fields = new Map();
  for (const rule of policies.flatMap((policy) => [...policy.values()])) {
    if (rule.shape !== 'exact' || !rule.args.size || (rule.hasMethodLink && !rule.methods.has('POST'))) continue;
    const formClass = rule.formClass ?? null;
    for (const { text } of expandRoutePattern(rule.route)) {
      if (!fields.has(`/${text}`)) fields.set(`/${text}`, new Map());
      const here = fields.get(`/${text}`);
      for (const [name, groups] of rule.removals) {
        if (!here.has(name)) here.set(name, []);
        here.get(name).push({ formClass, groups });
      }
    }
  }
  return fields;
}

/**
 * Buttons that send a field to an address where the firewall reads it as code, although it does not at another button, and
 * script addresses of a page with such fields that this check cannot read.
 */
function unevenButtons(file, source, exempt) {
  const { forms, unread } = postedForms(source);
  const groups = (address, name, formClass) => {
    const entry = exempt.get(address)?.get(name);
    if (!entry) return [];
    if (entry instanceof Set) return [...entry];
    return entry
      .filter((item) => item.formClass === null || formClass === null || item.formClass === formClass)
      .flatMap((item) => [...item.groups]);
  };
  const uneven = forms.flatMap((form) => [...form.targets].flatMap(([address, line]) => [...form.fields].flatMap((name) => {
    const missing = new Set([...form.targets.keys()].flatMap((other) => groups(other, name, form.formClass)));
    groups(address, name, form.formClass).forEach((group) => missing.delete(group));
    return missing.size ? [`${file}:${line}: sends ${name} to ${address}, where no exclusion names it for ${[...missing].sort().join(', ')}`] : [];
  })));
  const exempted = forms.some(({ targets, fields, formClass }) => [...targets.keys()].some((address) => [...fields].some((name) => groups(address, name, formClass).length)));
  const known = ADDRESSES_READ_BY_HAND.get(file.replaceAll(path.sep, '/')) ?? [];
  return [...uneven, ...unread.filter(({ value }) => exempted && !known.includes(value))
    .map(({ line, value }) => `${file}:${line}: a script sets an address that this check cannot read, or not for which form: ${value}`)];
}

// ---------------------------------------------------------------------------------------------
// Tests
// ---------------------------------------------------------------------------------------------

test('shouldFindEveryAnchoredRoute_inTheExclusionFiles', () => {
  const rules = allRules();
  // A parser that silently drops rules would make the main check below vacuous, so the parsed count is
  // held to a second count that shares no code with the parser: physical lines that open a SecRule on
  // the request path and name /carlos. A rule the parser skips, or one written in a shape it merges
  // with its neighbour, shows up as a difference here.
  const opensRouteRule = /^\s*SecRule\s+(?:REQUEST_URI|REQUEST_URI_RAW|REQUEST_FILENAME)\S*\s+"@\w+\s+\^?\/carlos(?:\(\?:;\[\^\/\]\*\)\?)?\//;
  for (const name of fs.readdirSync(WAF_DIR).filter((entry) => entry.endsWith('.conf')).sort()) {
    const independent = fs.readFileSync(path.join(WAF_DIR, name), 'utf8').split('\n')
      .filter((line) => !/^\s*#/.test(line) && opensRouteRule.test(line)).length;
    const parsed = rules.filter((rule) => rule.file === name).length;
    assert.equal(parsed, independent, `${name}: the parser found ${parsed} /carlos route rules but ${independent} lines open one`);
  }
  // And a floor just under today's 105, so that both counts collapsing to nothing cannot pass.
  assert.ok(rules.length >= 100, `expected the exclusion files to hold 100+ route rules (105 today), parsed ${rules.length}`);
  const routes = new Set(rules.map((rule) => rule.route));
  for (const known of [
    'CaseManagementEntry',
    'eform/addEForm',
    'rx/writeScript',
    'ws/(?:rs|services)/eform/json',
    'ws/(?:rs|services)/eform/[0-9]+/json',
    'ws/(?:rs|services)/eform/instance/[0-9]+(?:\\.json)?',
  ]) {
    assert.ok(routes.has(known), `the parser did not find the known route "${known}"`);
  }
  assert.ok(rules.every((rule) => /^\d+$/.test(rule.id)), 'every rule must carry the id of its head rule');
  // 1091, 1312 and 10092 remove no inspection. They only keep the audit record out for a whole family of
  // addresses, new ones included; WafAuditLogPrivacyRegressionTest pins that they do nothing else.
  assert.deepEqual(rules.filter((rule) => rule.shape !== 'exact').map((rule) => rule.id).sort(), ['10092', '1091', '1312'],
    'every exclusion is anchored with the (?:[;?]|$) terminator; a prefix match would also exclude unrelated URLs');
  assert.ok(fs.existsSync(path.join(WAF_DIR, 'REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf')));
});

test('shouldResolveEveryWafExclusionRoute_toPageOrServlet', () => {
  const routes = loadedRoutes();
  const problems = unresolvedRoutes(allRules(), routes);
  // assert.ok, not deepEqual: the diff of two arrays would print every message a second time.
  assert.ok(problems.length === 0, `${problems.length} WAF exclusion route(s) resolve to nothing:\n${problems.join('\n')}\n`);
  for (const wsRule of allRules().filter((rule) => rule.route.startsWith('ws/'))) {
    for (const candidate of expandRoutePattern(wsRule.route)) {
      assert.ok(resolvesRuleRoute(wsRule, candidate.text, routes),
        `WAF rule ${wsRule.id}: JAX-RS route /carlos/${candidate.text} did not resolve`);
    }
  }
  assert.equal(resolveRoute('/ws/services/efrom/json', routes), null,
    'a misspelled /ws/services/* route must not resolve via a servlet wildcard');
  assert.ok(resolveRoute('/ws/services/schedule/2026-01-01/999998/09:00/09:30/checkProvAvali', routes),
    'ScheduleService checkProvAvali must resolve on /ws/services');
  assert.equal(resolveRoute('/ws/services/recordUX/leftsideSummary', routes), null,
    'commented-out RecordUxService @Path must not resolve');
  assert.ok(resolveRoute('/ws/services/oauth/info', routes),
    'OAuthStatusService must resolve on /ws/services');
  assert.equal(resolveRoute('/ws/rs/oauth/info', routes), null,
    'OAuthStatusService is registered only on /services and must not resolve on /ws/rs');
  assert.ok(resolveRoute('/ws/services/demographics', routes) && resolveRoute('/ws/rs/demographics', routes),
    'class-root DemographicService endpoints must resolve alongside method-level @Path endpoints');
  for (const unserved of ['/ws/other/eform/json', '/ws/servcies/eform/json', '/ws/services', '/ws/FakeSoapService']) {
    assert.equal(resolveRoute(unserved, routes), null, `${unserved} must not resolve via a servlet wildcard`);
  }
  assert.equal(resolvePrefix('ws/services/efrom', routes), null,
    'a misspelled /ws/services prefix must not resolve via a servlet wildcard');
  assert.equal(resolvePrefix('ws/services/providerService/nonexistent', routes), null,
    'an unserved multi-segment JAX-RS prefix must not resolve');
  assert.ok(resolvePrefix('ws/services/eform', routes),
    'a valid /ws/services/eform prefix must resolve against registered JAX-RS routes');
  assert.ok(resolvePrefix('ws/services/eform/json', routes),
    'a multi-segment /ws/services/eform/json prefix must resolve against registered JAX-RS routes');
  assert.ok(resolvePrefix('ws/services/providerService/providers', routes),
    'a multi-segment class+method JAX-RS prefix must resolve against registered JAX-RS routes');
  assert.ok(resolveRoute('/ws/MeasurementService', routes),
    'a mapped Spring MVC SOAP service must resolve on /ws/<address>');
  assert.equal(javaBeansDecapitalize('EFormService'), 'EFormService');
  assert.equal(javaBeansDecapitalize('OscarRequestTokenService'), 'oscarRequestTokenService');
  assert.equal(javaBeansDecapitalize('X'), 'x');
  const strippedBlock = stripJavaComments(
    'class S {\n  String a = """\n  3" tape /* not a comment */\n  """;\n  // @Path("/dead")\n  @GET @Path(value = "/live")\n  public/*inline*/void live() {}\n}\n',
  );
  assert.ok(!strippedBlock.includes('/dead') && strippedBlock.includes('/live') && /public\s+void/.test(strippedBlock));
  assert.throws(() => stripJavaComments('class Broken { /* unterminated @Path("/ghost")'), /Unterminated Java block comment/);
  assert.throws(
    () => jaxrsRoutes(new Map([['io.github.carlos_emr.carlos.nonexistent.MissingResource', new Set(['/ws/services'])]])),
    /not found on disk/,
  );
  const rawEscapedPath = extractPathAnnotation('@org.springframework.web.bind.annotation.RequestMapping("/eform/{dataId: \\\\d+}/json")');
  assert.equal(rawEscapedPath, '/eform/{dataId: \\d+}/json');
  // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp -- regression assertion over fixed test template string
  const numericTemplate = new RegExp(`^/ws/services/${jaxrsTemplateToRegex(rawEscapedPath)}$`);
  assert.ok(numericTemplate.test('/ws/services/eform/42/json'));
  assert.equal(numericTemplate.test('/ws/services/eform/abc/json'), false);
  assert.equal(numericTemplate.test('/ws/services/eform/\\d+/json'), false);
  const syntheticSource = [
    'package demo;',
    '@SuppressFBWarnings(value = "IMC", justification = "resource class has no state; @PostMapping handled below")',
    '@org.springframework.stereotype.Component',
    '@org.springframework.web.bind.annotation.RequestMapping(value = "/qual", produces = "application/json;charset=UTF-8")',
    'public class QualifiedService {',
    '  public QualifiedService() {}',
    '  @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "validated in @PostMapping handler; see docs")',
    '  public String helper(String x) { return x; }',
    '  @org.springframework.web.bind.annotation.PostMapping("/protectedOnly") protected String hiddenProtected() { return ""; }',
    '  @org.springframework.web.bind.annotation.PostMapping("/staticOnly") public static String hiddenStatic() { return ""; }',
    '  @org.springframework.web.bind.annotation.RequestMapping("/verbless") public Object subResource() { return null; }',
    '  public/*c*/@org.springframework.web.bind.annotation.PostMapping(value = "/items/{id: \\\\d+}")',
    '  final @Nullable java.util.List<@NonNull String> save(String x) { return java.util.List.of(); }',
    '}',
  ].join('\n');
  const parsedUnit = parseJavaTopLevelUnit(stripJavaComments(syntheticSource));
  assert.equal(parsedUnit.className, 'QualifiedService');
  assert.equal(extractSpringComponentBeanId(parsedUnit.classAnnotations, parsedUnit.className), 'qualifiedService');
  const syntheticRoutes = extractJaxrsRoutesFromJavaSource(syntheticSource, ['/ws/services'], 'QualifiedService.java');
  const synthetic = { pages: [], servlets: [], jaxrs: syntheticRoutes, jaxws: new Set() };
  assert.ok(resolveRoute('/ws/services/qual/items/99', synthetic));
  assert.equal(resolveRoute('/ws/services/qual/items/abc', synthetic), null);
  assert.equal(resolveRoute('/ws/services/qual/protectedOnly', synthetic), null);
  assert.equal(resolveRoute('/ws/services/qual/staticOnly', synthetic), null);
  assert.equal(resolveRoute('/ws/services/qual/verbless', synthetic), null);
  assert.equal(resolveRoute('/ws/services/qual', synthetic), null);
  assert.equal(resolveRoute('/ws/services/items/99', synthetic), null);
  const deadClassRoutes = extractJaxrsRoutesFromJavaSource([
    'package demo;',
    '@RequestMapping("/deadOnly")',
    'public class DeadOnlyService {',
    '  // @GetMapping public void gone() {}',
    '}',
  ].join('\n'), ['/ws/services'], 'DeadOnlyService.java');
  assert.equal(deadClassRoutes.length, 0, 'a @RequestMapping class with zero active HTTP verb methods must expose zero routes');
});

test('shouldExemptTheSameFields_forEveryButtonOfAForm', () => {
  // A button with `formaction` sends every field of its form, also those that its handler never reads, and the
  // firewall reads them all: with a pasted link in the notes "Cancel" would answer 403, on a packaged install only.
  const exempt = exemptFieldsByAddress(fs.readdirSync(WAF_DIR).filter((name) => /^REQUEST-90\d-/.test(name))
    .map((name) => exemptArguments(path.join(WAF_DIR, name))));
  const pages = fs.readdirSync(PAGES_DIR, { recursive: true }).filter((name) => /\.jspf?$/.test(name)).sort();
  let forms = 0;
  const problems = pages.flatMap((name) => {
    const source = fs.readFileSync(path.join(PAGES_DIR, name), 'utf8');
    forms += postedForms(source).forms.filter(({ targets }) => targets.size > 1).length;
    return unevenButtons(name, source, exempt);
  });
  assert.ok(forms >= 10, `expected 10+ forms with several addresses, found ${forms}`);
  assert.deepEqual(problems, []);
  // The check itself: a button, or a script, sends the form to an address whose rule leaves something out for the field.
  const page = '<form method="post" name="F" action="<%= ctx("a>b") %>/a/Save"><textarea name="notes"></textarea>\n'
    + '<button formaction="${ctx}/a/Cancel">x</button></form>\n'
    + '<form method="post" action="/a/Other"></form>\n'
    + '<script>document.forms[0].action = "<%= ctx %>/a/Copy"; document.F.action=\'/a/Cut\'; document.G.action = "/a/Else";</script>';
  const notes = (...groups) => new Map([['notes', new Set(groups)], ['other', new Set(['xss'])]]);
  assert.deepEqual(unevenButtons('p.jsp', page, new Map([['/a/Save', notes('sqli', 'xss')], ['/a/Copy', notes('xss')], ['/a/Cut', notes('sqli', 'xss')]])),
    ['p.jsp:2: sends notes to /a/Cancel, where no exclusion names it for sqli, xss',
      'p.jsp:4: sends notes to /a/Copy, where no exclusion names it for sqli',
      'p.jsp:4: a script sets an address that this check cannot read, or not for which form: "/a/Else"']);
});

test('shouldNameThePage_whenTheAddressOfAScriptCannotBeRead', () => {
  const exempt = new Map([['/a/Save', new Map([['notes', new Set(['sqli'])]])]]);
  const page = (script, field = 'notes') => `<form method="post" name="F" action="/a/Save"><textarea name="${field}"></textarea></form>\n<form></form>\n${script}`;
  for (const script of ['document.F.action = target;', "var target = '/a/Copy'; document.F.action = target;", "document.F.action = '/a/' + kind;",
    "form.action = '/a/Save';", "document.forms['F_' + id].action = '/a/Copy';", "form.setAttribute('action', '/a/Copy');", "$('#F').attr('action', url);", "button.formAction = '/a/Copy';"]) {
    const problems = unevenButtons('p.jsp', page(script), exempt);
    assert.equal(problems.length, 1, script);
    assert.match(problems[0], /^p\.jsp:3: a script sets an address that this check cannot read, or not for which form: /);
    assert.deepEqual(unevenButtons('p.jsp', page(script, 'other'), exempt), [], 'no field of the page has an exclusion');
  }
  for (const script of ["// document.F.action = target;", "let saved = ''; saved = document.F.action; document.F.action = saved;",
    'document.F.action = "a/Save?x=" + y;', 'document.F.action = "/<%= home %>/a/Save";', 'if (document.F.action == target) go();']) {
    assert.deepEqual(unevenButtons('p.jsp', page(script), exempt), [], script);
  }
});

test('shouldKeepClinicalRequestAndResponseExceptionsOnExactRoutes_forMilestoneFixes', () => {
  // Source regex boundaries only. The real-engine suite must independently
  // check normalization, encoded paths, methods and CRS anomaly decisions.
  const rules = allRules();
  for (const [id, routes] of [
    ['1069', ['ws/rs/eform/json', 'ws/services/eform/json']],
    ['1070', ['ws/rs/eform/0/json', 'ws/services/eform/0/json']],
    ['1071', ['encounter/IncomingEncounter', 'encounter/chartspace', 'tickler/ListTicklers', 'casemgmt/ViewForward',
      'CaseManagementEntry', 'CaseManagementEntrySetUpMainEncounter']],
    ['1072', ['encounter/Measurements']], ['1073', ['tickler/ListTicklers']],
    ['1143', ['casemgmt/ViewForward', 'encounter/chartspace']], ['1144', ['CaseManagementEntrySetUpMainEncounter']],
    ['1189', ['CaseManagementEntry']],
    // Ontario DHDR (#3983): the override reason, and the replies that repeat DHDR's messages.
    ['1187', ['dhdr/consentDecision']], ['1300', ['dhdr/search']], ['1301', ['dhdr/consentDecision']],
    ['1302', ['dhdr/consentContext']], ['1303', ['dhdr/viewletOutcome']],
    ['1081', ['admin/dhdr/transactionLog']], ['1082', ['admin/dhdr/consentReport']],
    ['1083', ['admin/dhdr/consentReport']],
    // OntarioMD OLIS v4.4: the override reason, and the replies that carry OLIS/HIAL/CMS diagnostics.
    ['1184', ['olis/consentContext']], ['1185', ['olis/query']], ['1186', ['ereferral/sendMessage']],
    ['1188', ['olis/consentDecision']], ['1304', ['olis/query']], ['1305', ['olis/consentDecision']],
    ['1306', ['olis/consentContext']], ['1307', ['olis/viewletOutcome']],
    ['1308', ['admin/olis/transactionLog']], ['1309', ['admin/olis/consentReport']],
    ['1310', ['admin/olis/consentReport']],
    // The settings pages that take keys, certificates and passwords.
    ['1320', ['admin/olis/settings/save']], ['1321', ['admin/SaveHrmConfig']],
  ]) {
    const rule = rules.find((entry) => entry.id === id);
    assert.ok(rule, `missing rule ${id}`);
    assert.equal(rule.shape, 'exact');
    assert.deepEqual(expandRoutePattern(rule.route).map((entry) => entry.text).sort(), [...routes].sort());
    // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp -- built from repository WAF exclusion rule fixtures
    const pattern = new RegExp(`^${CONTEXT}${rule.route}${TERMINATOR}`);
    for (const route of routes) {
      for (const suffix of ['', '?x=1', ';jsessionid=abc']) assert.ok(pattern.test(`${CONTEXT}${route}${suffix}`));
      for (const suffix of ['Extra', '/Other', '/../../admin']) assert.equal(pattern.test(`${CONTEXT}${route}${suffix}`), false);
      assert.equal(pattern.test(`/other/${route}`), false);
      const wrongCase = route === route.toLowerCase() ? route.toUpperCase() : route.toLowerCase();
      assert.equal(pattern.test(`${CONTEXT}${wrongCase}`), false);
    }
  }
});

test('shouldKeepFhirSearchTermsOutOfTheAuditLog_forEveryAddressForm', () => {
  // Rule 1317 removes the audit log parts that hold the address, headers and body. A form of the address it
  // misses writes the names in a patient search to the log, so the empty path after the slash counts too.
  const rule = allRules().find((entry) => entry.id === '1317');
  assert.ok(rule, 'missing rule 1317');
  // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp -- built from the repository WAF exclusion rule
  const pattern = new RegExp(`^${CONTEXT}${rule.route}${TERMINATOR}`);
  for (const resource of ['Patient', 'ServiceRequest', 'Task', 'Appointment', 'Communication', 'QuestionnaireResponse',
    'DocumentReference', 'Practitioner', 'Organization']) {
    for (const rest of ['', '?name=FAKE', ';x=1?name=FAKE', '/', '/?name=FAKE', '/;x=1?name=FAKE', '//?name=FAKE',
      '/_search', '/7', '/7?_format=json', '/7/_history/1']) {
      assert.ok(pattern.test(`${CONTEXT}fhir/r4/${resource}${rest}`), `${resource}${rest} would reach the audit log`);
    }
    for (const rest of ['X', 'X?name=FAKE', '-list/7', 'X/7']) {
      assert.equal(pattern.test(`${CONTEXT}fhir/r4/${resource}${rest}`), false, `${resource}${rest} is another address`);
    }
  }
  for (const other of ['fhir/r4/metadata', 'fhir/r5/Patient/7', 'x/fhir/r4/Patient/7']) {
    assert.equal(pattern.test(`${CONTEXT}${other}`), false, `${other} is another address`);
  }
});

test('shouldKeepNativeFormEndpointsOutOfTheAuditLog_forEveryRoute', () => {
  const rule = allRules().find((entry) => entry.id === '1410');
  assert.ok(rule, 'missing rule 1410');
  assert.equal(rule.shape, 'exact');
  const expected = ['form/native', 'form/nativeSave', 'form/nativeDraft', 'form/nativeInvoke',
    'form/nativeWindow', 'form/nativeReport', 'form/nativeExport', 'form/nativeHistory'];
  assert.deepEqual(expandRoutePattern(rule.route).map((entry) => entry.text).sort(), [...expected].sort());
  // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp -- built from repository WAF exclusion rule
  const pattern = new RegExp(`^${CONTEXT}${rule.route}${TERMINATOR}`);
  for (const route of expected) {
    for (const suffix of ['', '?form=fake&demographic_no=7', ';jsessionid=abc']) {
      assert.ok(pattern.test(`${CONTEXT}${route}${suffix}`), `${route}${suffix} would reach the audit log`);
    }
    for (const suffix of ['Extra', '/Other', '/../../admin']) {
      assert.equal(pattern.test(`${CONTEXT}${route}${suffix}`), false, `${route}${suffix} is another address`);
    }
    assert.equal(pattern.test(`/other/${route}`), false);
    assert.equal(pattern.test(`${CONTEXT}${route.toUpperCase()}`), false);
  }
  for (const other of ['form/nativeAsset', 'form/nativeHandlers', 'form/SaveForm']) {
    assert.equal(pattern.test(`${CONTEXT}${other}`), false, `${other} is not covered by rule 1410`);
  }
});

test('shouldExpandAlternationsAndOptionalGroups_intoRequiredRoutes', () => {
  const required = (pattern) => expandRoutePattern(pattern).filter((route) => !route.optional).map((route) => route.text);
  assert.deepEqual(required('eform/addEForm'), ['eform/addEForm']);
  assert.deepEqual(required('ws/rs/eform/(?:[0-9]+/)?json'), ['ws/rs/eform/json']);
  assert.deepEqual(expandRoutePattern('ws/rs/eform/(?:[0-9]+/)?json').map((route) => route.text).sort(),
    ['ws/rs/eform/0/json', 'ws/rs/eform/json']);
  assert.deepEqual(required('ws/(?:rs|services)/eform/(?:[0-9]+/)?json').sort(),
    ['ws/rs/eform/json', 'ws/services/eform/json']);
  assert.deepEqual(expandRoutePattern('ws/(?:rs|services)/eform/(?:[0-9]+/)?json').map((route) => route.text).sort(),
    ['ws/rs/eform/0/json', 'ws/rs/eform/json', 'ws/services/eform/0/json', 'ws/services/eform/json']);
  assert.deepEqual(required('rx/(?:writeScript|deleteStashCard)').sort(), ['rx/deleteStashCard', 'rx/writeScript']);
  assert.deepEqual(required('a/(?:b|c(?:d)?)/e').sort(), ['a/b/e', 'a/c/e']);
  assert.throws(() => expandRoutePattern('a/(?=b)'), /unsupported group construct/);
});

test('shouldReportRuleIdAndRoute_whenAnActionIsRenamed', () => {
  // The negative control: without it a resolver that accepted everything would pass the check above.
  const rules = [
    { file: 'x.conf', line: 10, id: '1030', shape: 'exact', route: 'eform/addEForm' },
    { file: 'x.conf', line: 20, id: '1031', shape: 'exact', route: 'eform/addEFormRenamed' },
    { file: 'x.conf', line: 30, id: '1032', shape: 'exact', route: 'ws/rs/eform/(?:[0-9]+/)?json' },
  ];
  const routes = {
    pages: [{ path: '/eform/addEForm', controller: 'AddEForm' }],
    // No servlet mapping covers /ws, so the REST exclusion has nothing to protect.
    servlets: [],
  };
  const problems = unresolvedRoutes(rules, routes);
  assert.equal(problems.length, 2);
  assert.match(problems[0], /WAF rule 1031 \(x\.conf:20\): route \/carlos\/eform\/addEFormRenamed/);
  assert.match(problems[1], /WAF rule 1032 \(x\.conf:30\): route \/carlos\/ws\/rs\/eform\/json/);
  assert.deepEqual(unresolvedRoutes(rules.slice(0, 1), routes), []);
});

test('shouldNotTreatCatchAllFilterMappings_asRouteResolution', () => {
  const real = servletPatterns();
  assert.ok(!real.includes('/*'), 'the /* catch-all must never count as a route');
  assert.ok(!real.includes('/ws/*'), 'the service mappings must be scoped to their endpoints');
  assert.ok(real.includes('/ws/rs/*') && real.includes('/ws/services/*') && real.includes('/ws/oauth/*'));
  // The PMMFilter is mapped on /PMmodule/*; being a filter it must not make an arbitrary route resolve.
  assert.ok(!real.includes('/PMmodule/*'), 'filter mappings are not servlet mappings');
  assert.equal(resolveRoute('/PMmodule/definitelyNotARoute', loadedRoutes()), null);
});

test('shouldReadEveryAddress_fromTheRouteTable', () => {
  const real = pageAddresses();
  assert.ok(real.length > 1000, `expected 1,000+ pages, found ${real.length}`);
  assert.ok(real.every((entry) => entry.path.startsWith('/')));
  assert.ok(real.some((entry) => entry.path === '/eform/addEForm'));
  assert.ok(wildcardMatches('/a/*', '/a/b'));
  assert.ok(!wildcardMatches('/a/*', '/a/b/c'));
  assert.ok(wildcardMatches('/a/**', '/a/b/c'));
});

test('shouldRequireMatchingVerb_whenResolvingMethodScopedEformRoutes', () => {
  const jaxrs = extractJaxrsRoutesFromJavaSource(
    '@RequestMapping("/eform") public class Template { @PatchMapping("/json") public void update() {} }',
    ['/ws/rs', '/ws/services'], 'Template.java',
  );
  for (const bus of ['/ws/rs', '/ws/services']) {
    const route = bus + '/eform/json';
    assert.ok(resolveRoute(route, { jaxrs }));
    assert.ok(resolveRoute(route, { jaxrs }, 'PATCH'));
    assert.equal(resolveRoute(route, { jaxrs }, 'POST'), null);
  }

  const instance = allRules().find((rule) => rule.id === '1076');
  const getOnly = extractJaxrsRoutesFromJavaSource(
    '@RequestMapping("/eform") public class Instance { @GetMapping("/instance/{fdid}") public void read() {} '
    + '@PutMapping("/moved/{fdid}") public void reviseEFormInstance() {} }',
    ['/ws/rs', '/ws/services'], 'Instance.java',
  );
  for (const bus of ['ws/rs', 'ws/services']) {
    const candidate = `${bus}/eform/instance/42`;
    assert.ok(resolveRoute(`/${candidate}`, { jaxrs: getOnly }, 'GET'));
    assert.equal(resolvesRuleRoute(instance, candidate, { jaxrs: getOnly }), false);
  }
  assert.equal(unresolvedRoutes([instance], { jaxrs: getOnly }).length, 2);
});

test('shouldTolerateMatrixParamsAndDisableAuditEngine_forSensitiveAuditOffRules', () => {
  const byFileAndId = new Map();
  for (const name of ['main.conf', 'REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf']) {
    for (const { text } of logicalLines(fs.readFileSync(path.join(WAF_DIR, name), 'utf8'))) {
      const rule = parseSecRule(text);
      if (!rule) continue;
      const id = /(?:^|[,\s])id:(\d+)/.exec(rule.actions);
      if (id) byFileAndId.set(`${name}:${id[1]}`, rule);
    }
  }
  const cases = [
    ['main.conf:10092', [
      '/carlos/fhir/r4/Patient?identifier=x',
      '/carlos;jsessionid=1/fhir;a=1/r4;b=2/Patient',
      '/carlos/oneId/callback?code=x',
      '/carlos;a=1/oneId;b=2/callback?code=x',
      '/carlos/smart/consent?request=x',
      '/carlos;a=1/smart;b=2/consent;c=3?request=x',
      '/carlos/logout',
      '/carlos;a=1/logout;jsessionid=1',
    ], [
      '/carlos/fhir/r4',
      '/carlos/oneIdOther/callback',
      '/carlos/smart/consentOther',
      '/carlos/logoutOther',
      '/carlos/login',
    ]],
    ['REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf:1091', [
      '/carlos/oneId/callback?code=x',
      '/carlos;a=1/oneId;b=2/callback?code=x',
    ], ['/carlos/oneIdOther/callback']],
    ['REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf:1094', [
      '/carlos/logout',
      '/carlos;a=1/logout;jsessionid=1',
    ], ['/carlos/logoutOther']],
    ['REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf:1312', [
      '/carlos/fhir/r4/Patient',
      '/carlos;a=1/fhir;b=2/r4;c=3/Patient',
    ], ['/carlos/fhir/r4']],
    ['REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf:1316', [
      '/carlos/smart/consent',
      '/carlos;a=1/smart;b=2/consent;c=3?request=x',
    ], ['/carlos/smart/consentOther']],
  ];
  for (const [key, allowed, rejected] of cases) {
    const rule = byFileAndId.get(key);
    assert.ok(rule, `missing rule ${key}`);
    assert.ok(rule.actions.includes('ctl:auditEngine=Off'), `${key} must set ctl:auditEngine=Off`);
    assert.ok(!rule.actions.includes('ctl:auditLogParts=-ABCEFI'), `${key} must not rely on partial auditLogParts`);
    const rx = /^@rx\s+(.*)$/.exec(rule.operator);
    assert.ok(rx, `${key} must use @rx`);
    // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp -- regression assertion over packaged ModSecurity rules
    const pattern = new RegExp(rx[1]);
    for (const uri of allowed) assert.ok(pattern.test(uri), `${key} should match ${uri}`);
    for (const uri of rejected) assert.equal(pattern.test(uri), false, `${key} should not match ${uri}`);
  }
});

test('shouldExemptJwksJsonWithTargetedFamilies_forSmartSaveClientRule1324', () => {
  const before = exemptArguments(path.join(WAF_DIR, 'REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf'));
  const rule = before.get('1324');
  assert.ok(rule, 'missing rule 1324');
  assert.equal(rule.route, 'admin/smart/saveClient');
  assert.deepEqual([...rule.methods], ['POST']);
  assert.deepEqual([...rule.removals.get('clientSecret')].sort(), ['OWASP_CRS']);
  assert.deepEqual([...rule.removals.get('jwksJson')].sort(), [
    'attack-injection-php',
    'attack-protocol',
    'attack-rce',
    'attack-sqli',
    'attack-xss',
  ]);
});
