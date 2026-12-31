#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/**
 * Shows whether pages look the same before and after a change, see docs/architecture/pages.md, "Compare a page with the
 * one before". It opens the answers that a page test has recorded in a browser, as the server drew them, with their
 * scripts and as they are printed, and compares the pictures.
 *
 *   node scripts/compare-page-look.js /tmp/pages/before /tmp/pages/after [options]
 *
 *   --webapp-before <folder>   the scripts, style sheets and images of the old pages, if the change touched them as well
 *   --pictures <folder>        keeps the pictures of the pages that differ
 *
 * The files come from the web application. Nothing else is asked for: no server, no other site. An answer that it
 * cannot compare, and a script or style sheet that it does not find, are named. Exit 0: all pages were compared and look
 * the same.
 */
const fs = require('node:fs');
const path = require('node:path');
const {launchTestChromium} = require('./lib/test-chromium');

const WEBAPP = path.join(__dirname, '../src/main/webapp');
const ORIGIN = 'http://127.0.0.1';
const VIEW = {width: 1000, height: 800};
const TYPES = {'.js': 'text/javascript', '.css': 'text/css', '.svg': 'image/svg+xml', '.json': 'application/json', '.png': 'image/png',
  '.gif': 'image/gif', '.jpg': 'image/jpeg', '.ico': 'image/x-icon', '.woff2': 'font/woff2', '.woff': 'font/woff', '.html': 'text/html'};
const VIEWS = {'as drawn by the server': {javaScriptEnabled: false}, 'with its scripts': {javaScriptEnabled: true},
  'in print': {javaScriptEnabled: true, media: 'print'}};
const SHOWN = 12;
const ATTEMPTS = 4;

/** One answer of a page test. PageRecording.java says what the lines are. */
function readRecording(file) {
  const [request, status, , policy, failure, ...body] = fs.readFileSync(file, 'utf8').split('\n');
  return {address: request.replace(/^\w+ /, ''), status: Number(status), policy, failure, body: body.join('\n')};
}

const isPage = ({body}) => body.trimStart().startsWith('<');

/** Why two answers cannot be compared, as lines. There are none if they can. */
function obstaclesTo(old, now) {
  if (!old || !now) return [`only ${old ? 'before' : 'after'}`];
  const failed = Object.entries({before: old, after: now}).filter(([, {status, failure}]) => failure || status >= 500)
    .map(([side, {status, failure}]) => `${side}: ${failure || `status ${status}`}`);
  if (failed.length || isPage(old) === isPage(now)) return failed;
  return [`a page only ${isPage(old) ? 'before' : 'after'}`];
}

/** The file behind an address: /carlos/js/x.js is js/x.js of the web application. */
function fileOf(webapp, address) {
  const parts = decodeURIComponent(new URL(address).pathname).split('/').slice(1);
  if (parts.some((part) => part === '..' || part === 'WEB-INF')) return null;
  return [parts, parts.slice(1)].map((names) => path.join(webapp, ...names))
    .find((file) => fs.existsSync(file) && fs.statSync(file).isFile()) ?? null;
}

/** Everything that the user can see: the texts, the controls and the pictures with their place and their look. */
function measure() {
  const seen = [];
  const walker = document.createTreeWalker(document.documentElement, NodeFilter.SHOW_ELEMENT | NodeFilter.SHOW_TEXT);
  for (let node = walker.nextNode(); node; node = walker.nextNode()) {
    const element = node.nodeType === Node.TEXT_NODE ? node.parentElement : node;
    const words = node.nodeType === Node.TEXT_NODE ? node.data.replace(/\s+/g, ' ').trim() : '';
    // A button without a name is what a link was: its text stands for it.
    if (node === element ? !element.matches('input, select, textarea, button[name], img') : !words) continue;
    const range = document.createRange();
    if (node !== element) range.selectNodeContents(node);
    const box = (node === element ? element : range).getBoundingClientRect();
    if (!box.width || !box.height) continue;
    const style = getComputedStyle(element);
    seen.push({
      what: words ? `"${words.slice(0, 50)}"` : `${element.localName} ${element.getAttribute('name') ?? element.getAttribute('src') ?? element.id}`,
      place: [box.x + scrollX, box.y + scrollY].map(Math.round).join(','), size: [box.width, box.height].map(Math.round).join('x'),
      color: style.color, font: `${style.fontStyle} ${style.fontWeight} ${style.fontSize} ${style.fontFamily}`,
      line: style.textDecorationLine, background: style.backgroundColor, border: style.borderTopWidth, pointer: style.cursor,
    });
  }
  return seen;
}

function differencesBetween(old, now) {
  const lines = [];
  for (let at = 0; at < Math.max(old.length, now.length); at++) {
    const [was, is] = [old[at], now[at]];
    if (was?.what !== is?.what) {
      // From here on the lists do not stand side by side any more.
      lines.push(`${was?.what ?? 'nothing'} -> ${is?.what ?? 'nothing'}`);
      break;
    }
    const changed = Object.keys(was).filter((key) => was[key] !== is[key]).map((key) => `${key} ${was[key]} -> ${is[key]}`);
    if (changed.length) lines.push(`${was.what}: ${changed.join('; ')}`);
  }
  return lines;
}

async function open(browser, recording, webapp, {javaScriptEnabled, media = 'screen'}) {
  const context = await browser.newContext({viewport: VIEW, javaScriptEnabled, reducedMotion: 'reduce'});
  const page = await context.newPage();
  await page.emulateMedia({media});
  const [refused, missing] = [[], []];
  page.on('dialog', (dialog) => dialog.dismiss());
  page.on('pageerror', (failure) => refused.push(failure.message));
  page.on('console', (message) => {
    if (message.type() === 'error' && !/Failed to load resource/.test(message.text())) refused.push(message.text());
  });
  await page.clock.setFixedTime(new Date('2026-06-15T12:00:00'));
  let isOpen = false;
  await context.route('**/*', async (route) => {
    const address = route.request().url();
    if (!isOpen) {
      isOpen = true;
      const headers = recording.policy ? {'Content-Security-Policy': recording.policy.replaceAll(' | ', ', ')} : {};
      return route.fulfill({contentType: 'text/html; charset=UTF-8', headers, body: recording.body});
    }
    const file = address.startsWith(ORIGIN + '/') ? fileOf(webapp, address) : null;
    if (!file) {
      if (['script', 'stylesheet'].includes(route.request().resourceType())) missing.push(address.replace(ORIGIN, '').replace(/[?#].*/, ''));
      return route.fulfill({status: 404, body: ''});
    }
    return route.fulfill({contentType: TYPES[path.extname(file)] ?? 'application/octet-stream', body: fs.readFileSync(file)});
  });
  await page.goto(ORIGIN + recording.address, {waitUntil: javaScriptEnabled ? 'networkidle' : 'load'});
  await page.evaluate(() => document.fonts.ready.then(() => true));
  const picture = await page.screenshot({fullPage: true, animations: 'disabled', caret: 'hide'});
  const seen = await page.evaluate(measure);
  await context.close();
  return {picture, seen, refused, missing};
}

/** The number of points that differ and the area that they are in. */
async function pointsBetween(browser, old, now) {
  const page = await browser.newPage();
  try {
    return await page.evaluate(async (pictures) => {
      const [was, is] = await Promise.all(pictures.map(async (data) => {
        const image = new Image();
        image.src = `data:image/png;base64,${data}`;
        await image.decode();
        const canvas = new OffscreenCanvas(image.width, image.height).getContext('2d');
        canvas.drawImage(image, 0, 0);
        return canvas.getImageData(0, 0, image.width, image.height);
      }));
      if (was.width !== is.width || was.height !== is.height) return `the page is ${was.width}x${was.height} -> ${is.width}x${is.height}`;
      const [a, b] = [new Uint32Array(was.data.buffer), new Uint32Array(is.data.buffer)];
      let [count, left, top, right, bottom] = [0, was.width, was.height, 0, 0];
      a.forEach((point, at) => {
        if (point === b[at]) return;
        const [x, y] = [at % was.width, Math.floor(at / was.width)];
        count++;
        [left, top, right, bottom] = [Math.min(left, x), Math.min(top, y), Math.max(right, x), Math.max(bottom, y)];
      });
      return count ? `${count} points differ, between ${left},${top} and ${right},${bottom}` : '';
    }, [old, now].map((picture) => picture.toString('base64')));
  } finally {
    await page.close();
  }
}

/**
 * Opens both pages until a picture of the one is a picture of the other. With its scripts a page need not look the same each
 * time: a table script that sets the widths of its columns gets others if it is faster than the font.
 */
async function openBoth(browser, sides, view) {
  const [olds, nows] = [[], []];
  let points = '';
  for (let attempt = 0; attempt < (view.javaScriptEnabled ? ATTEMPTS : 1); attempt++) {
    const [was, is] = await Promise.all(sides.map(([recording, webapp]) => open(browser, recording, webapp, view)));
    olds.push(was);
    nows.push(is);
    if (olds.some((old) => nows.some((now) => old.picture.equals(now.picture)))) return {was, is, points: ''};
    points = await pointsBetween(browser, was.picture, is.picture);
    if (!points) break;
  }
  return {was: olds.at(-1), is: nows.at(-1), points};
}

/**
 * Compares one page. `lines` is empty if it looks the same. `missing` names the files without which a picture is not the
 * whole page.
 */
async function compare(browser, old, now, {webappBefore = WEBAPP, webapp = WEBAPP} = {}) {
  const lines = [];
  const pictures = [];
  const missing = new Set();
  const errors = new Set();
  for (const [name, view] of Object.entries(VIEWS)) {
    const {was, is, points} = await openBoth(browser, [[old, webappBefore], [now, webapp]], view);
    if (points) {
      const differences = differencesBetween(was.seen, is.seen);
      lines.push(`${name}: ${points}`, ...differences.slice(0, SHOWN).map((line) => '  ' + line));
      if (differences.length > SHOWN) lines.push(`  and ${differences.length - SHOWN} more`);
      pictures.push([name, was.picture, is.picture]);
    }
    is.refused.filter((message) => !was.refused.includes(message)).forEach((message) => errors.add(`new error: ${message.slice(0, 300)}`));
    Object.entries({before: was, after: is}).forEach(([side, {missing: files}]) => files.forEach((file) => missing.add(`${side}: no file ${file}`)));
  }
  return {lines: [...lines, ...errors], pictures, missing: [...missing]};
}

/** The end of the report. */
function summary(states) {
  const count = (state) => states.filter((one) => one === state).length;
  const all = states.length - count('no page');
  const others = [['DIFFERENT', 'different'], ['NOT COMPARED', 'not compared']].filter(([state]) => count(state))
    .map(([state, words]) => `, ${count(state)} ${words}`).join('');
  const lines = [`${count('same')} of ${all} pages look the same${others}`];
  if (count('no page')) lines.push(`${count('no page')} answers are no pages, such as a redirect: PageComparison has compared them`);
  return lines;
}

async function main(args) {
  const options = {};
  const folders = [];
  while (args.length) {
    const argument = args.shift();
    if (argument === '--webapp-before') options.webappBefore = args.shift();
    else if (argument === '--pictures') options.pictures = args.shift();
    else folders.push(argument);
  }
  if (folders.length !== 2) throw new Error('Usage: compare-page-look.js <before> <after> [--webapp-before <folder>] [--pictures <folder>]');
  const recordings = folders.map((folder) => new Map(fs.readdirSync(folder).filter((name) => name.endsWith('.page'))
    .map((name) => [name.slice(0, -5), readRecording(path.join(folder, name))])));
  const names = [...new Set(recordings.flatMap((side) => [...side.keys()]))].sort();
  const browser = await launchTestChromium();
  const states = [];
  const known = new Map();
  try {
    for (const name of names) {
      const [old, now] = recordings.map((side) => side.get(name));
      let result = {lines: [], pictures: [], missing: obstaclesTo(old, now)};
      if (!result.missing.length) {
        if (!isPage(old)) {
          states.push('no page');
          continue;
        }
        const key = JSON.stringify([old, now].map(({body, policy}) => [body, policy]));
        if (!known.has(key)) known.set(key, await compare(browser, old, now, options));
        result = known.get(key);
      }
      const state = result.lines.length ? 'DIFFERENT' : result.missing.length ? 'NOT COMPARED' : 'same';
      states.push(state);
      console.log(`${state.padEnd(12)} ${name}`);
      [...result.lines, ...result.missing].forEach((line) => console.log('    ' + line));
      if (!options.pictures) continue;
      fs.mkdirSync(options.pictures, {recursive: true});
      for (const [view, ...both] of result.pictures) {
        both.forEach((picture, at) => fs.writeFileSync(
          path.join(options.pictures, `${name}-${view.replaceAll(' ', '-')}-${at ? 'after' : 'before'}.png`), picture));
      }
    }
  } finally {
    await browser.close();
  }
  summary(states).forEach((line) => console.log(line));
  return states.includes('same') && states.every((state) => state === 'same' || state === 'no page');
}

module.exports = {compare, fileOf, main, readRecording};

if (require.main === module) {
  main(process.argv.slice(2)).then((isSame) => { process.exitCode = isSame ? 0 : 1; }, (failure) => {
    console.error(failure.message);
    process.exitCode = 2;
  });
}
