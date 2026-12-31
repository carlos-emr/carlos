/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// The shared page script (js/carlosPage.js) in a browser, under the script policy of the finished pages.
const assert = require('node:assert/strict');
const {createHash} = require('node:crypto');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const {after, before, beforeEach, test} = require('node:test');
const {launchTestChromium} = require('./lib/test-chromium');

const POLICY = "script-src 'self'; script-src-attr 'none'";
const webapp = (file) => fs.readFileSync(path.join(__dirname, '../src/main/webapp', file), 'utf8');
const carlosPage = webapp('js/carlosPage.js');
const sri = (text) => 'sha384-' + createHash('sha384').update(text).digest('base64');

/** Address -> what the server answers; a function is asked at each request. */
const answers = new Map();
let browser, server, base, page, problems, asked;

const html = (body, scripts = '') => `<!DOCTYPE html><html><head><script src="/carlosPage.js"></script>${scripts}</head><body>${body}</body></html>`;

before(async () => {
  browser = await launchTestChromium();
  server = http.createServer(async (request, response) => {
    asked.push(request.url);
    const answer = answers.get(request.url);
    const {status = 200, body, wait} = typeof answer === 'string' ? {body: answer} : answer ?? {status: 404, body: ''};
    if (wait) await wait;
    response.writeHead(status, {
      'Content-Type': request.url.endsWith('.js') ? 'text/javascript' : 'text/html; charset=utf-8',
      'Content-Security-Policy': POLICY,
    });
    response.end(body);
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  base = `http://127.0.0.1:${server.address().port}`;
});

after(async () => {
  await browser?.close();
  server?.closeAllConnections();
  server?.close();
});

beforeEach(async () => {
  answers.clear();
  answers.set('/carlosPage.js', carlosPage);
  answers.set('/favicon.ico', '');
  asked = [];
  problems = [];
  await page?.context().close();
  page = await (await browser.newContext()).newPage();
  page.setDefaultTimeout(10000);
  page.on('console', (message) => { if (message.type() === 'error') problems.push(message.text()); });
  page.on('pageerror', (error) => problems.push(error.message));
});

/** Opens a page whose script file holds the given text. */
async function open(body, script = '') {
  answers.set('/page.js', `'use strict'; window.seen = [];\n${script}`);
  answers.set('/page', html(body, '<script defer src="/page.js"></script>'));
  await page.goto(base + '/page');
}
const seen = () => page.evaluate(() => window.seen);

test('a control calls the function of its action with itself and the event', async () => {
  await open('<button id="b" data-on-click="notes.sign" data-note="17"><i id="i">Sign</i></button>',
    `carlosPage.on('click', {'notes.sign': (control, event) => seen.push([control.id, control.dataset.note, event.type])});`);
  await page.click('#i');
  assert.deepEqual(await seen(), [['b', '17', 'click']]);
  assert.deepEqual(problems, []);
});

test('an outer control is called after the inner one unless that stops the event', async () => {
  const add = `carlosPage.on('click', {inner: () => seen.push('inner'), outer: () => seen.push('outer'),
    last: (control, event) => { seen.push('last'); event.stopPropagation(); }});`;
  await open('<div data-on-click="outer"><b id="a" data-on-click="inner">a</b><b id="c" data-on-click="last">c</b></div>', add);
  await page.click('#a');
  await page.click('#c');
  assert.deepEqual(await seen(), ['inner', 'outer', 'last']);
});

test('the browser goes on unless the function prevents it, whatever that returns', async () => {
  await open('<form action="/sent"><button id="send" data-on-click="returns.false">Send</button></form>'
      + '<form action="/refused" data-on-submit="refuse"><button id="stay">Stay</button></form>',
    `carlosPage.on('click', {'returns.false': () => false});
     carlosPage.on('submit', {refuse: (form, event) => { seen.push('refused'); event.preventDefault(); }});`);
  await page.click('#stay');
  assert.deepEqual(await seen(), ['refused']);
  answers.set('/sent?', 'sent');
  await page.click('#send');
  await page.waitForURL(base + '/sent?');
});

test('focus, blur and a failed picture reach only the element where they happen', async () => {
  await open('<div data-on-focus="outer"><input id="field" data-on-focus="enter" data-on-blur="leave"></div><input id="next">'
      + '<img data-on-error="missing" data-src="/none.png">',
    `carlosPage.on('focus', {outer: () => seen.push('outer'), enter: () => seen.push('enter')});
     carlosPage.on('blur', {leave: () => seen.push('leave')});
     carlosPage.on('error', {missing: (image) => seen.push(image.tagName)});
     document.querySelector('img').src = '/none.png';`);
  await page.waitForFunction(() => window.seen.includes('IMG'));
  await page.focus('#field');
  await page.focus('#next');
  assert.deepEqual(await seen(), ['IMG', 'enter', 'leave']);
});

test('an action that no script has is reported', async () => {
  await open('<button id="b" data-on-click="nobody">x</button>');
  await page.click('#b');
  assert.deepEqual(problems, ['No script has the action nobody for click']);
});

test('two scripts cannot take the same action or the same part', async () => {
  await open('', `carlosPage.on('click', {a: () => {}}); carlosPage.start('p', () => {});
    for (const again of [() => carlosPage.on('click', {a: () => 1}), () => carlosPage.start('p', () => 1),
      () => carlosPage.on('click', {b: undefined})]) {
      try { again(); seen.push('accepted'); } catch (error) { seen.push(error.message); }
    }`);
  assert.deepEqual(await seen(), ['Two scripts have an action for click with the name a', 'Two scripts have a start with the name p', 'The action b is not a function']);
});

test('a file that a loader runs again starts the new part with its new functions', async () => {
  const file = `(function () { let count = 0;
    carlosPage.on('click', {count: () => { count++; seen.push(count); }});
    carlosPage.start('part', (part) => seen.push(part.id)); }());`;
  await open('<button id="b" data-on-click="count">b</button><div id="one" data-start="part"></div>', file);
  await page.click('#b');
  answers.set('/again.js', file);
  await page.evaluate(async () => {
    document.querySelector('#one').outerHTML = '<div id="two" data-start="part"></div>';
    await new Promise((done) => {
      const script = document.createElement('script');
      script.src = '/again.js';
      script.onload = done;
      document.head.append(script);
    });
  });
  await page.click('#b');
  assert.deepEqual(await seen(), ['one', 1, 'two', 1]);
  assert.deepEqual(problems, []);
});

test('Enter and Space press an element that says it is a button, and a real button or link only once', async () => {
  await open('<span id="s" role="button" tabindex="0" data-on-click="press">s</span><button id="b" role="button" data-on-click="press">b</button>'
      + '<a id="l" href="#" role="button" data-on-click="press">l</a>',
    `carlosPage.on('click', {press: (control) => seen.push(control.id)});`);
  for (const id of ['s', 'b', 'l']) {
    await page.focus('#' + id);
    await page.keyboard.press('Enter');
    await page.keyboard.press('Space');
  }
  assert.deepEqual(await seen(), ['s', 's', 'b', 'b', 'l', 'l']);
});

test('a link that is there for its look only does not move the page', async () => {
  await open('<a id="a" href="#" data-on-click="press"><i id="i">x</i></a><a id="c" href="#top" data-on-click="press">y</a>',
    `carlosPage.on('click', {press: (control) => seen.push(control.id)});`);
  await page.click('#i');
  assert.equal(page.url(), base + '/page');
  await page.click('#c');
  assert.equal(page.url(), base + '/page#top');
  assert.deepEqual(await seen(), ['a', 'c']);
});

test('each part starts once with its settings', async () => {
  await open(`<ul data-start="list" data-settings='{"size":2}'></ul><ul data-start="list" data-settings='{"size":3}'></ul>`,
    `carlosPage.start('list', (list) => seen.push(JSON.parse(list.dataset.settings).size));
     document.addEventListener('DOMContentLoaded', () => carlosPage.begin(document));`);
  assert.deepEqual(await seen(), [2, 3]);
});

test('a part that cannot start is reported and does not keep the others from starting', async () => {
  await open('<p data-start="bad"></p><p id="good" data-start="good"></p>',
    `carlosPage.start('bad', () => { throw new Error('no settings'); });
     carlosPage.start('good', (part) => seen.push(part.id));`);
  assert.deepEqual(await seen(), ['good']);
  assert.deepEqual(problems, ['no settings']);
});

test('a part that is loaded later brings its script file and starts', async () => {
  const late = `carlosPage.start('late', (part) => seen.push(part.id));
    carlosPage.on('click', {'late.press': () => seen.push('pressed')});`;
  answers.set('/late.js', late);
  const part = (id) => `<p id="${id}" data-start="late"><button data-on-click="late.press">x</button></p>
    <script src="/late.js" integrity="${sri(late)}"></script>`;
  answers.set('/part?n=1', part('one'));
  answers.set('/part?n=2', part('two'));
  await open('<div id="here">waiting</div>', 'window.go = (address) => carlosPage.load(document.getElementById("here"), address);');
  await page.evaluate(() => go('/part?n=1'));
  await page.click('#here button');
  await page.evaluate(() => go('/part?n=2'));
  assert.deepEqual(await seen(), ['one', 'pressed', 'two']);
  assert.equal(asked.filter((address) => address === '/late.js').length, 1);
  assert.equal(await page.locator('#here script').count(), 0);
  assert.deepEqual(problems, []);
});

test('a file that the page has without its version is not loaded again', async () => {
  answers.set('/late.js', 'seen.push("loaded")');
  answers.set('/part', '<p>part</p><script src="/late.js?v=17"></script>');
  await open('<div id="here"></div><script src="/late.js" defer></script>');
  await page.evaluate(() => carlosPage.load(document.getElementById('here'), '/part'));
  assert.equal(await page.textContent('#here'), 'part');
  assert.deepEqual(await seen(), ['loaded']);
  assert.deepEqual(problems, []);
});

test('a script file with other content than announced does not run', async () => {
  answers.set('/late.js', 'seen.push("ran")');
  answers.set('/part', `<p id="p">x</p><script src="/late.js" integrity="${sri('something else')}"></script>`);
  await open('<div id="here">before</div>');
  const message = await page.evaluate(() => carlosPage.load(document.getElementById('here'), '/part').then(() => 'inserted', (error) => error.message));
  assert.equal(message, 'A script file could not be loaded: /late.js');
  assert.equal(await page.textContent('#here'), 'before');
  assert.deepEqual(await seen(), []);
});

test('an inline script of a part is dropped and reported', async () => {
  await open('<div id="here"></div>');
  await page.evaluate(() => carlosPage.insert(document.getElementById('here'), '<p>text</p><script>seen.push("ran")</script>'));
  assert.equal(await page.innerHTML('#here'), '<p>text</p>');
  assert.deepEqual(await seen(), []);
  assert.deepEqual(problems, ['A part of a page has an inline script, which does not run']);
});

test('of two loads the later one stays, also when its answer comes first', async () => {
  let release;
  answers.set('/slow', {body: 'slow', wait: new Promise((resolve) => { release = resolve; })});
  answers.set('/fast', 'fast');
  await open('<div id="here"></div>', `window.both = () => { const here = document.getElementById('here');
    window.first = carlosPage.load(here, '/slow'); return carlosPage.load(here, '/fast'); };`);
  await page.evaluate(() => both());
  release();
  await page.evaluate(() => first);
  assert.equal(await page.textContent('#here'), 'fast');
});

test('a refused load changes nothing and tells its status', async () => {
  answers.set('/refused', {status: 403, body: 'no'});
  await open('<div id="here">before</div>');
  assert.equal(await page.evaluate(() => carlosPage.load(document.getElementById('here'), '/refused').catch((error) => error.status)), 403);
  assert.equal(await page.textContent('#here'), 'before');
});

test('a window opened by a link tells the page behind it and closes', async () => {
  answers.set('/child', html('<button id="done" data-on-click="child.done">x</button>', '<script defer src="/child.js"></script>'));
  answers.set('/child.js', `carlosPage.on('click', {'child.done': () => {
    carlosPage.tell('carlos:note-signed', {note: 17, tags: ['a']}); window.close(); }});`);
  await open('<a id="open" href="/child" data-on-click="open-window" data-window="notes" data-window-size="500x400">x</a>',
    `window.addEventListener('carlos:note-signed', (event) => seen.push(event.detail));`);
  const [child] = await Promise.all([page.waitForEvent('popup'), page.click('#open')]);
  assert.equal(await child.evaluate(() => window.name), 'notes');
  await Promise.all([child.waitForEvent('close'), child.click('#done')]);
  assert.deepEqual(await seen(), [{note: 17, tags: ['a']}]);
  assert.equal(page.url(), base + '/page');
});

test('without a window behind it, telling does nothing', async () => {
  await open('');
  assert.deepEqual(await page.evaluate(() => [carlosPage.opener(), carlosPage.tell('carlos:x', {})]), [null, false]);
  assert.deepEqual(problems, []);
});

test('a window whose opener shows another site by now gets no hold of it', async () => {
  answers.set('/child', html(''));
  await open('<a id="open" href="/child" data-on-click="open-window">x</a>');
  const [child] = await Promise.all([page.waitForEvent('popup'), page.click('#open')]);
  await child.waitForLoadState();
  assert.equal(await child.evaluate(() => carlosPage.opener() !== null), true);
  await page.goto(base.replace('127.0.0.1', 'localhost') + '/page');
  assert.deepEqual(await child.evaluate(() => [carlosPage.opener(), carlosPage.tell('carlos:x')]), [null, false]);
});

test('the first field of a page gets the focus, with its text selected', async () => {
  await open('<input id="other"><input id="field" value="FAKE" data-start="focus">');
  assert.equal(await page.evaluate(() => document.activeElement.id), 'field');
  await page.keyboard.type('x');
  assert.equal(await page.inputValue('#field'), 'x');
});

test('a table is sorted and searched with the options and texts from its attributes', async () => {
  const library = 'library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js';
  answers.set('/jquery.js', webapp('library/jquery/jquery-3.7.1.min.js'));
  answers.set('/tables.js', webapp(library));
  answers.set('/carlosTable.js', webapp('js/carlosTable.js'));
  answers.set('/fr.json', '{"zeroRecords": "Aucune ligne"}');
  answers.set('/page', html(`<table id="t" data-start="carlos.table" data-page-length="25" data-order='[[1, "desc"]]' data-language='{"url": "/fr.json"}'>
    <thead><tr><th>Name</th><th>Number</th></tr></thead>
    <tbody><tr><td>b</td><td>1</td></tr><tr><td>a</td><td>3</td></tr><tr><td>c</td><td>2</td></tr></tbody></table>`,
    ['jquery', 'tables', 'carlosTable'].map((name) => `<script defer src="/${name}.js"></script>`).join('')));
  await page.goto(base + '/page');
  await page.waitForSelector('#t_filter input');
  assert.deepEqual(await page.locator('#t tbody td:first-child').allTextContents(), ['a', 'c', 'b']);
  assert.equal(await page.inputValue('#t_length select'), '25');
  await page.fill('#t_filter input', 'nobody');
  assert.equal(await page.textContent('#t tbody'), 'Aucune ligne');
  assert.deepEqual(problems, []);
});
