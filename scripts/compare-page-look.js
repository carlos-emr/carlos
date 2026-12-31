#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/**
 * Shows whether pages look the same before and after a change, see docs/architecture/pages.md, "Compare a page with the
 * one before". It opens the answers that a page test has recorded in a browser, as the server drew them and with
 * their scripts, and compares the pictures.
 *
 *   node scripts/compare-page-look.js /tmp/pages/before /tmp/pages/after [options]
 *
 *   --webapp-before <folder>   the scripts, style sheets and images of the old pages, if the change touched them as well
 *   --pictures <folder>        keeps the pictures of the pages that differ
 *
 * The files come from the web application. Nothing else is asked for: no server, no other site.
 */
const fs = require('node:fs');
const path = require('node:path');
const {launchTestChromium} = require('./lib/test-chromium');

const WEBAPP = path.join(__dirname, '../src/main/webapp');
const ORIGIN = 'http://127.0.0.1';
const VIEW = {width: 1000, height: 800};
const TYPES = {'.js': 'text/javascript', '.css': 'text/css', '.svg': 'image/svg+xml', '.json': 'application/json', '.png': 'image/png',
  '.gif': 'image/gif', '.jpg': 'image/jpeg', '.ico': 'image/x-icon', '.woff2': 'font/woff2', '.woff': 'font/woff', '.html': 'text/html'};
const SHOWN = 12;
const ATTEMPTS = 4;

/** One answer of a page test. PageRecording.java says what the lines are. */
function readRecording(file) {
  const [request, status, , policy, , ...body] = fs.readFileSync(file, 'utf8').split('\n');
  return {address: request.replace(/^\w+ /, ''), status: Number(status), policy, body: body.join('\n')};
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

async function open(browser, recording, webapp, javaScriptEnabled) {
  const context = await browser.newContext({viewport: VIEW, javaScriptEnabled, reducedMotion: 'reduce'});
  const page = await context.newPage();
  const refused = [];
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
    if (!file) return route.fulfill({status: 404, body: ''});
    return route.fulfill({contentType: TYPES[path.extname(file)] ?? 'application/octet-stream', body: fs.readFileSync(file)});
  });
  await page.goto(ORIGIN + recording.address, {waitUntil: javaScriptEnabled ? 'networkidle' : 'load'});
  await page.evaluate(() => document.fonts.ready.then(() => true));
  const picture = await page.screenshot({fullPage: true, animations: 'disabled', caret: 'hide'});
  const seen = await page.evaluate(measure);
  await context.close();
  return {picture, seen, refused};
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
async function openBoth(browser, sides, javaScriptEnabled) {
  const [olds, nows] = [[], []];
  let points = '';
  for (let attempt = 0; attempt < (javaScriptEnabled ? ATTEMPTS : 1); attempt++) {
    const [was, is] = await Promise.all(sides.map(([recording, webapp]) => open(browser, recording, webapp, javaScriptEnabled)));
    olds.push(was);
    nows.push(is);
    if (olds.some((old) => nows.some((now) => old.picture.equals(now.picture)))) return {was, is, points: ''};
    points = await pointsBetween(browser, was.picture, is.picture);
    if (!points) break;
  }
  return {was: olds.at(-1), is: nows.at(-1), points};
}

/** Compares one page. `lines` is empty if it looks the same. */
async function compare(browser, old, now, {webappBefore = WEBAPP, webapp = WEBAPP} = {}) {
  const lines = [];
  const pictures = [];
  for (const [javaScriptEnabled, view] of [[false, 'as drawn by the server'], [true, 'with its scripts']]) {
    const {was, is, points} = await openBoth(browser, [[old, webappBefore], [now, webapp]], javaScriptEnabled);
    if (points) {
      const differences = differencesBetween(was.seen, is.seen);
      lines.push(`${view}: ${points}`, ...differences.slice(0, SHOWN).map((line) => '  ' + line));
      if (differences.length > SHOWN) lines.push(`  and ${differences.length - SHOWN} more`);
      pictures.push([view, was.picture, is.picture]);
    }
    const before = new Set(was.refused);
    lines.push(...new Set(is.refused.filter((message) => !before.has(message)).map((message) => `new error: ${message.slice(0, 300)}`)));
  }
  return {lines, pictures};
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
  const names = fs.readdirSync(folders[1]).filter((name) => name.endsWith('.page') && fs.existsSync(path.join(folders[0], name)));
  const browser = await launchTestChromium();
  let [same, all] = [0, 0];
  const known = new Map();
  try {
    for (const name of names) {
      const [old, now] = folders.map((folder) => readRecording(path.join(folder, name)));
      if (old.status !== 200 || now.status !== 200 || ![old, now].every(({body}) => body.trimStart().startsWith('<'))) continue;
      all++;
      const key = JSON.stringify([old, now].map(({body, policy}) => [body, policy]));
      if (!known.has(key)) known.set(key, await compare(browser, old, now, options));
      const {lines, pictures} = known.get(key);
      same += lines.length ? 0 : 1;
      console.log(`${lines.length ? 'DIFFERENT' : 'same     '} ${name.slice(0, -5)}`);
      lines.forEach((line) => console.log('    ' + line));
      if (!options.pictures) continue;
      fs.mkdirSync(options.pictures, {recursive: true});
      for (const [view, ...both] of pictures) {
        both.forEach((picture, at) => fs.writeFileSync(
          path.join(options.pictures, `${name.slice(0, -5)}-${view.replaceAll(' ', '-')}-${at ? 'after' : 'before'}.png`), picture));
      }
    }
  } finally {
    await browser.close();
  }
  console.log(`${same} of ${all} pages look the same`);
  return same === all && all > 0;
}

module.exports = {compare, fileOf, main, readRecording};

if (require.main === module) {
  main(process.argv.slice(2)).then((isSame) => { process.exitCode = isSame ? 0 : 1; }, (failure) => {
    console.error(failure.message);
    process.exitCode = 2;
  });
}
