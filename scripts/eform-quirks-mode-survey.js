#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/**
 * eForm QUIRKS-MODE SURVEY: measures what CARLOS's document-mode change does to legacy eForms.
 *
 * WHY THIS EXISTS
 * Most OSCAR-era eForms have no DOCTYPE, so a browser lays them out in quirks mode when the stored
 * HTML is served as written. CARLOS parses every rendered form through
 * ConvertToEdoc.parseDocument, which prepends "<!DOCTYPE html>" to any form whose trimmed text
 * does not start with a doctype; the page and its PDF are therefore laid out in standards mode.
 * This script renders each form three ways in Chromium and compares the geometry of its visible
 * form controls:
 *
 *   A  as authored (the stored HTML served verbatim: quirks mode for a doctype-less form)
 *   B  Doctype alone (A with the ConvertToEdoc prepend rule applied)
 *   C  B plus a low-precedence stylesheet of the
 *      quirks-only UA rules and "px" added to unitless CSS lengths (see quirksEmulation()).
 *
 * For overlay forms (fields absolutely positioned over a large background image) displacement is
 * measured relative to that image, so a uniform page shift does not count. A control counts as
 * "moved" when its box differs by more than 2 px (any edge or size) between A and the variant.
 *
 * It renders the form only: no CARLOS server, no toolbar, no APCache values. Each form's own
 * images, styles and scripts are served from its folder; a script or stylesheet that is not there
 * is looked up by file name under src/main/webapp (CARLOS's bundled copies, e.g. jQuery).
 *
 * Local developer tool, not part of CI. Corpus: carlos-emr/eformbox, or a directory of a clinic's
 * exported eForm HTML. Findings and method: docs/eform-corpus-soak-method.md.
 *
 * USAGE
 *   node scripts/eform-quirks-mode-survey.js <corpusDir> [--out results.json] [--js on|off]
 *        [--media screen|print] [--limit N] [--workers N] [--all]
 *
 *   --media print applies the forms' print style sheets, as the PDF renderer does before printing,
 *   so controls in a hidden "DoNotPrint" button bar drop out and the result describes the PDF.
 *
 *   --js off (default on) renders without scripts: fast, but forms that set their background
 *   image from script then measure as artifacts. --all also renders forms that already declare a
 *   doctype. CARLOS serves those unchanged, so A, B and C are the same page and any movement
 *   reported for them is noise from the harness or the form's own scripts.
 *
 * Every run first renders two built-in controls and refuses to report if they do not behave as
 * known: a unitless "left:300" field must move between A and B and return under C, and a
 * standards-mode form must not move between A and B. A scan with no known answer in it can
 * read as "clean" when it is broken (docs/eform-corpus-soak-method.md, "Traps").
 */
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');

const WEBAPP = path.join(__dirname, '..', 'src', 'main', 'webapp');
const MOVED_PX = 2;
const FAR_PX = 10;

/**
 * The string ConvertToEdoc.parseDocument hands to jsoup: unchanged when the text, trimmed of
 * characters up to U+0020 as Java's String.trim() does, starts with "<!doctype" (any case);
 * otherwise "<!DOCTYPE html>\n" followed by the text. jsoup keeps the first doctype it reads, so a
 * form whose authored doctype follows a leading comment is also laid out in standards mode.
 */
function carlosDocumentString(html) {
  let i = 0;
  while (i < html.length && html.charCodeAt(i) <= 0x20) i++;
  return html.slice(i, i + 9).toLowerCase() === '<!doctype' ? html : '<!DOCTYPE html>\n' + html;
}

const LENGTH_PROPERTIES = '(left|top|right|bottom|width|height|min-width|min-height|max-width|max-height|font-size|'
  + 'letter-spacing|word-spacing|text-indent|vertical-align|margin(?:-(?:top|right|bottom|left))?|'
  + 'padding(?:-(?:top|right|bottom|left))?|border(?:-(?:top|right|bottom|left))?-width|border-spacing|'
  + 'background-position)';
const UNITLESS_LENGTH = new RegExp('(^|[^\\w-])' + LENGTH_PROPERTIES
  + '(\\s*:\\s*)(-?\\d+(?:\\.\\d+)?(?:\\s+-?\\d+(?:\\.\\d+)?)*)(\\s*)(?=[;"\'}!]|$)', 'gim');

/**
 * Adds "px" to the non-zero unitless numbers that quirks mode reads as pixels for these
 * properties (the Quirks Mode Standard's "unitless length quirk"). Standards mode drops such a
 * declaration entirely. line-height is deliberately absent: a unitless line-height is valid in
 * both modes and means a multiplier.
 */
function addPxToUnitlessLengths(css) {
  return css.replace(UNITLESS_LENGTH, (match, before, property, colon, values, space) => before + property + colon
    + values.split(/\s+/).map((value) => (Number(value) === 0 ? value : value + 'px')).join(' ') + space);
}

/**
 * The quirks-mode-only UA rules this Chromium applies that move eForm fields, in a cascade layer
 * so that every unlayered author rule outranks them, as a UA rule would be outranked.
 */
const QUIRKS_UA_RULES = '<style id="carlos-quirks-emulation">'
  + fs.readFileSync(path.join(WEBAPP, '../resources/eform/legacy-layout.css'), 'utf8') + '</style>';

/** Variant C: the Compatibility layer. Rewrites style attributes and style elements, then B. */
function quirksEmulation(html) {
  const rewritten = html
    .replace(/(\bstyle\s*=\s*")([^"]*)(")/gi, (m, open, css, close) => open + addPxToUnitlessLengths(css) + close)
    .replace(/(\bstyle\s*=\s*')([^']*)(')/gi, (m, open, css, close) => open + addPxToUnitlessLengths(css) + close)
    .replace(/(<style[^>]*>)([\s\S]*?)(<\/style>)/gi, (m, open, css, close) => open + addPxToUnitlessLengths(css) + close);
  return carlosDocumentString(rewritten).replace(/^(\s*<!doctype[^>]*>)/i, '$1' + QUIRKS_UA_RULES);
}

/** Reads a corpus file as UTF-8, falling back to windows-1252 bytes (as latin1) when not valid UTF-8. */
function readForm(file) {
  const bytes = fs.readFileSync(file);
  try {
    return new TextDecoder('utf-8', { fatal: true, ignoreBOM: true }).decode(bytes);
  } catch {
    return bytes.toString('latin1');
  }
}

/**
 * Compares the visible controls of two renders of the same form. A control that sits on a page
 * image (an IMG of at least 300 x 300 px in render A) is measured relative to that image, so a
 * multi-page form whose later pages move down together with their own backgrounds does not count
 * as misaligned. Any other control is measured against the page. Size changes count as movement.
 */
function compare(a, b) {
  if (a.boxes.length !== b.boxes.length) return { domMismatch: true };
  const pages = [];
  a.boxes.forEach((box, i) => { if (box.tag === 'IMG' && box.w * box.h >= 300 * 300) pages.push(i); });
  const pageUnder = (box) => {
    const cx = box.x + box.w / 2;
    const cy = box.y + box.h / 2;
    let best = -1;
    for (const i of pages) {
      const p = a.boxes[i];
      if (cx >= p.x && cx <= p.x + p.w && cy >= p.y && cy <= p.y + p.h && (best < 0 || p.w * p.h > a.boxes[best].w * a.boxes[best].h)) best = i;
    }
    return best;
  };
  let controls = 0, positioned = 0, onPage = 0, moved = 0, far = 0, max = 0;
  a.boxes.forEach((p, i) => {
    if (!p.control) return;
    const q = b.boxes[i];
    controls++;
    if (p.position === 'absolute' || p.position === 'fixed') positioned++;
    const page = pageUnder(p);
    if (page >= 0) onPage++;
    const shift = page < 0 ? [0, 0] : [b.boxes[page].x - a.boxes[page].x, b.boxes[page].y - a.boxes[page].y];
    const d = Math.max(Math.abs(q.x - p.x - shift[0]), Math.abs(q.y - p.y - shift[1]),
      Math.abs(q.w - p.w), Math.abs(q.h - p.h));
    if (d > MOVED_PX) moved++;
    if (d > FAR_PX) far++;
    max = Math.max(max, d);
  });
  // An overlay form places most of its fields absolutely over a page image (a scanned requisition).
  const overlay = controls > 0 && positioned / controls >= 0.5 && onPage / controls >= 0.5;
  return { controls, overlay, moved, far, max: Math.round(max), heightChange: b.height - a.height };
}

/** One label per form, for the summary table. */
function bucket(result) {
  if (!result || result.domMismatch) return 'not comparable';
  if (result.controls === 0) return 'no visible controls';
  if (result.moved === 0) return 'aligned (<= 2 px)';
  if (result.far === 0) return 'off by 2-10 px';
  const share = result.far / result.controls;
  if (share < 0.25) return '> 10 px, under a quarter of controls';
  if (share < 0.75) return '> 10 px, a quarter to three quarters';
  return '> 10 px, three quarters or more';
}

async function measure(page) {
  return page.evaluate(() => {
    const boxes = Array.from(document.querySelectorAll('body *'))
      .filter((element) => element.id !== 'carlos-quirks-emulation')
      .map((element) => {
        const r = element.getBoundingClientRect();
        const style = getComputedStyle(element);
        // A control inside a hidden container (a DoNotPrint button bar under print media) has no boxes.
        const control = /^(INPUT|TEXTAREA|SELECT|BUTTON)$/.test(element.tagName)
          && !(element.tagName === 'INPUT' && element.type === 'hidden') && element.getClientRects().length > 0;
        return { x: r.left, y: r.top, w: r.width, h: r.height, tag: element.tagName, position: style.position, control };
      });
    return { mode: document.compatMode, height: document.documentElement.scrollHeight, boxes };
  });
}

function webappIndex() {
  const index = new Map();
  if (!fs.existsSync(WEBAPP)) return index;
  (function walk(dir) {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
      const full = path.join(dir, entry.name);
      if (entry.isDirectory()) { if (entry.name !== 'WEB-INF') walk(full); }
      else if (/\.(js|css)$/i.test(entry.name) && !index.has(entry.name.toLowerCase())) index.set(entry.name.toLowerCase(), full);
    }
  })(WEBAPP);
  return index;
}

const MIME = { '.png': 'image/png', '.jpg': 'image/jpeg', '.jpeg': 'image/jpeg', '.gif': 'image/gif', '.bmp': 'image/bmp',
  '.css': 'text/css', '.js': 'application/javascript', '.svg': 'image/svg+xml' };

async function survey(forms, { javaScript, workers, media = 'screen', onProgress }) {
  const { chromium } = require('playwright');
  const fallback = javaScript ? webappIndex() : new Map();
  const browser = await chromium.launch();
  const results = [];
  const queue = forms.slice();
  async function worker() {
    const context = await browser.newContext({ serviceWorkers: 'block', javaScriptEnabled: javaScript, viewport: { width: 1280, height: 1000 } });
    const page = await context.newPage();
    // Large scanned pages can take longer than 15 seconds to decode under concurrent load.
    page.setDefaultTimeout(60000);
    // The PDF renderer emulates print media before it prints, so --media print measures the PDF layout.
    await page.emulateMedia({ media });
    let served = '';
    let folder = new Map();
    let emulating = false;
    await context.routeWebSocket('**/*', (socket) => socket.close());
    await context.route('**/*', (route) => {
      const url = new URL(route.request().url());
      if (url.hostname !== 'eform.survey.test') return route.abort();
      if (url.pathname === '/form.html') {
        return route.fulfill({ status: 200, contentType: 'text/html; charset=utf-8', body: served });
      }
      let baseName;
      try {
        baseName = decodeURIComponent(url.pathname.split('/').pop() || '');
      } catch {
        return route.fulfill({ status: 400, body: '' });
      }
      const name = (url.searchParams.get('imagefile') || baseName)
        .replace(/^\$\{oscar_image_path\}/, '').toLowerCase();
      const file = folder.get(name) || fallback.get(name);
      if (!file) return route.fulfill({ status: 404, body: '' });
      let body = fs.readFileSync(file);
      if (emulating && folder.has(name) && /\.css$/i.test(file)) body = addPxToUnitlessLengths(body.toString('utf8'));
      return route.fulfill({ status: 200, contentType: MIME[path.extname(file).toLowerCase()] || 'application/octet-stream', body });
    });
    while (queue.length) {
      const form = queue.shift();
      folder = new Map(fs.readdirSync(path.dirname(form.file), { withFileTypes: true })
        .filter((entry) => entry.isFile() && Object.hasOwn(MIME, path.extname(entry.name).toLowerCase()))
        .map(({ name }) => [name.toLowerCase(), path.join(path.dirname(form.file), name)]));
      const authored = readForm(form.file);
      const result = { path: form.label, changed: form.changed };
      try {
        const shots = {};
        const carlos = carlosDocumentString(authored);
        // The layer is for forms written without a doctype; any other form is served as is.
        const variants = [['A', authored], ['B', carlos], ['C', carlos === authored ? authored : quirksEmulation(authored)]];
        if (javaScript) variants.splice(1, 0, ['A2', authored]);
        for (const [key, html] of variants) {
          served = html;
          emulating = key === 'C' && carlos !== authored;
          await page.goto('http://eform.survey.test/form.html', { waitUntil: 'load' });
          if (javaScript) await page.waitForTimeout(1500);
          shots[key] = await measure(page);
        }
        result.modes = { authored: shots.A.mode, carlos: shots.B.mode };
        if (shots.A2) result.repeat = compare(shots.A, shots.A2);
        result.carlos = compare(shots.A, shots.B);
        result.emulated = compare(shots.A, shots.C);
      } catch (error) {
        result.error = String(error.message || error).slice(0, 200);
      }
      results.push(result);
      if (onProgress) onProgress(results.length, forms.length);
    }
    await context.close();
  }
  try {
    await Promise.all(Array.from({ length: workers }, worker));
  } finally {
    await browser.close();
  }
  return results;
}

/** Renders the two built-in controls; throws unless each behaves as known. */
async function checkControls(javaScript, media) {
  const dir = fs.mkdtempSync(path.join(require('node:os').tmpdir(), 'eform-quirks-controls-'));
  try {
    fs.writeFileSync(path.join(dir, 'quirks.html'),
      '<html><body><form><input style="position:absolute; left:300; top:400; width:120"></form></body></html>');
    fs.mkdirSync(path.join(dir, 'standards'));
    fs.writeFileSync(path.join(dir, 'standards', 'standards.html'),
      '<!DOCTYPE html><html><body><form><input style="position:absolute; left:300px; top:400px"></form></body></html>');
    const [quirks, standards] = await survey([
      { file: path.join(dir, 'quirks.html'), label: 'control: unitless left' },
      { file: path.join(dir, 'standards', 'standards.html'), label: 'control: standards form' },
    ], { javaScript, media, workers: 1 });
    const problems = [];
    if (quirks.error || standards.error) problems.push(quirks.error || standards.error);
    else {
      if (quirks.modes.authored !== 'BackCompat' || quirks.modes.carlos !== 'CSS1Compat') problems.push('quirks control: modes ' + JSON.stringify(quirks.modes));
      if (!(quirks.carlos.far === 1 && quirks.emulated.moved === 0)) problems.push('quirks control: expected a far move under B and none under C');
      if (standards.carlos.moved !== 0 || standards.emulated.moved !== 0) problems.push('standards control moved');
    }
    if (problems.length) throw new Error('built-in controls failed, results would not be trustworthy: ' + problems.join('; '));
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
}

function findForms(root, includeStandards) {
  const forms = [];
  const seen = new Set();
  (function walk(dir) {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true }).sort((x, y) => x.name.localeCompare(y.name))) {
      const full = path.join(dir, entry.name);
      if (entry.isDirectory()) { if (entry.name !== '.git' && entry.name !== 'node_modules') walk(full); continue; }
      if (!entry.isFile() || !/\.html?$/i.test(entry.name)) continue;
      const digest = crypto.createHash('sha256').update(fs.readFileSync(full)).digest('hex');
      if (seen.has(digest)) continue; // the eformbox corpus carries most packages twice
      seen.add(digest);
      const html = readForm(full);
      const changed = carlosDocumentString(html) !== html;
      if (changed || includeStandards) forms.push({ file: full, label: path.relative(root, full), changed });
    }
  })(root);
  return { forms, distinct: seen.size };
}

/** Only counts and fixed bucket labels belong on stdout. Paths and errors stay in the --out report. */
function publicSummary(distinct, results) {
  let errors = 0, unstableRepeatRenders = 0;
  const declaredDoctype = { controls: 0, moved: 0, incomparable: 0 };
  const tables = { overlay: new Map(), other: new Map() };
  for (const result of results) {
    // A form whose script lays it out differently on two renders of the same HTML says nothing
    // about the document mode; count it apart rather than as a mode change.
    const unstable = result.repeat?.moved > 0;
    if (unstable) unstableRepeatRenders++;
    if (result.error) {
      errors++;
      continue;
    }
    if (!result.changed) {
      declaredDoctype.controls += result.emulated.controls || 0;
      declaredDoctype.moved += result.emulated.moved || 0;
      if (result.emulated.domMismatch) declaredDoctype.incomparable++;
    }
    const table = tables[result.carlos && result.carlos.overlay ? 'overlay' : 'other'];
    for (const [variant, key] of [['Doctype alone (B)', 'carlos'], ['Compatibility layer (C)', 'emulated']]) {
      const label = unstable ? 'unstable between two authored renders' : bucket(result[key]);
      const row = table.get(label) || { 'Doctype alone (B)': 0, 'Compatibility layer (C)': 0 };
      row[variant]++;
      table.set(label, row);
    }
  }
  const forms = Object.fromEntries(Object.entries(tables).map(([name, rows]) =>
    [name, Object.fromEntries([...rows.entries()].sort())]));
  return { distinct, rendered: results.length, errors, declaredDoctype, unstableRepeatRenders, forms };
}

async function main(argv) {
  const args = { js: 'on', media: 'screen', workers: 4, out: null, limit: Infinity, all: false, dir: null };
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--js') args.js = argv[++i];
    else if (arg === '--workers') args.workers = Number(argv[++i]);
    else if (arg === '--media') args.media = argv[++i];
    else if (arg === '--out') args.out = argv[++i];
    else if (arg === '--limit') args.limit = Number(argv[++i]);
    else if (arg === '--all') args.all = true;
    else if (!args.dir && !arg.startsWith('--')) args.dir = arg;
    else throw new Error('Unexpected survey argument');
  }
  if (!Number.isSafeInteger(args.workers) || args.workers < 1 || !args.dir
      || (args.limit !== Infinity && (!Number.isSafeInteger(args.limit) || args.limit < 1))
      || !['on', 'off'].includes(args.js) || !['screen', 'print'].includes(args.media)) {
    console.error('usage: node scripts/eform-quirks-mode-survey.js <corpusDir> [--out file] [--js on|off] [--media screen|print] [--limit N] [--workers N] [--all]');
    process.exitCode = 2;
    return;
  }
  const javaScript = args.js === 'on';
  await checkControls(javaScript, args.media);
  const { forms, distinct } = findForms(path.resolve(args.dir), args.all);
  const selected = forms.slice(0, args.limit);
  console.error(`${distinct} distinct forms; ${forms.filter((f) => f.changed).length} get CARLOS's doctype; rendering ${selected.length}`);
  const results = await survey(selected, { javaScript, media: args.media, workers: args.workers,
    onProgress: (done, total) => { if (done % 50 === 0 || done === total) console.error(`${done}/${total}`); } });
  console.log(JSON.stringify(publicSummary(distinct, results), null, 2));
  if (args.out) fs.writeFileSync(args.out, JSON.stringify(results, null, 1));
  if (!distinct || results.some((r) => r.error)) process.exitCode = 1;
}

module.exports = { readForm, carlosDocumentString, addPxToUnitlessLengths, quirksEmulation, bucket, compare,
  publicSummary, QUIRKS_UA_RULES };

if (require.main === module) {
  main(process.argv.slice(2)).catch(() => {
    console.error('eForm survey failed. Check the arguments, Chromium installation and access to the input and output files.');
    process.exitCode = 1;
  });
}
