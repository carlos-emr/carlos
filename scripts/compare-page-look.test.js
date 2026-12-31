/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const {after, before, test} = require('node:test');
const {launchTestChromium} = require('./lib/test-chromium');
const {compare, fileOf, main, readRecording} = require('./compare-page-look');

const OLD = `<body bgcolor="#eeeeee"><table border="0" width="300"><tr><td align="right" width="20%"><font color="red">Good</font></td>
  <td><a href="#" onclick="pick()">Pick</a></td></tr></table></body>`;
const NEW = `<style>body {background: #eeeeee} table {width: 300px} .answer {text-align: right; width: 20%; color: red}
  button {all: unset; color: -webkit-link; text-decoration: underline; cursor: pointer}</style>
  <body><table><tr><td class="answer">Good</td><td><button type="button" data-on-click="pick">Pick</button></td></tr></table></body>`;

let browser, folder;
const page = (body, policy = '') => ({address: '/carlos/x', status: 200, policy, body});

before(async () => {
  browser = await launchTestChromium();
  folder = fs.mkdtempSync(path.join(os.tmpdir(), 'page-look-'));
  fs.mkdirSync(path.join(folder, 'webapp/js'), {recursive: true});
  fs.writeFileSync(path.join(folder, 'webapp/js/x.js'), 'document.body.append("from a file")');
});
after(async () => {
  await browser?.close();
  fs.rmSync(folder, {recursive: true, force: true});
});

test('a page that is written in another way and looks the same is the same', async () => {
  assert.deepEqual((await compare(browser, page(OLD), page(NEW))).lines, []);
});

test('a difference is described with its place and its text', async () => {
  const {lines, pictures} = await compare(browser, page(OLD), page(NEW.replace('color: red', 'color: blue')));
  assert.match(lines[0], /^as drawn by the server: \d+ points differ, between \d+,\d+ and \d+,\d+$/);
  assert.equal(lines[1], '  "Good": color rgb(255, 0, 0) -> rgb(0, 0, 255)');
  assert.match(lines[2], /^with its scripts: /);
  assert.deepEqual(pictures.map(([view]) => view), ['as drawn by the server', 'with its scripts', 'in print']);
});

test('scripts run under the policy of the page, with the files of the application only', async () => {
  const files = {webapp: path.join(folder, 'webapp'), webappBefore: path.join(folder, 'webapp')};
  const linked = '<p>Text</p><script src="/carlos/js/x.js"></script>';
  const inline = '<p>Text</p><script>document.body.append("from a file")</script>';
  assert.deepEqual((await compare(browser, page(inline), page(linked, "script-src 'self'"), files)).lines, []);
  const {lines} = await compare(browser, page(linked), page(inline, "script-src 'self'"), files);
  assert.ok(lines.some((line) => /^new error: .*Content Security Policy/.test(line)), lines.join('\n'));
  assert.ok(lines.some((line) => line.startsWith('with its scripts: ')), lines.join('\n'));
});

test('a page that is not drawn the same each time is compared more than once', async (t) => {
  const files = {webapp: path.join(folder, 'webapp'), webappBefore: path.join(folder, 'webapp')};
  const linked = page('<p>Text</p><script src="/carlos/js/x.js"></script>');
  const read = fs.readFileSync;
  let answers = ['narrow', 'wide', 'narrow'];
  t.mock.method(fs, 'readFileSync', (file, ...more) => (file.endsWith('x.js') ? `document.body.append("${answers.shift() ?? 'wide'}")` : read(file, ...more)));
  assert.deepEqual((await compare(browser, linked, linked, files)).lines, []);
  answers = Array.from({length: 8}, (_, at) => `always another width ${at}`);
  assert.match((await compare(browser, linked, linked, files)).lines[0], /^with its scripts: \d+ points differ/);
  assert.deepEqual(answers, []);
});

test('an address leads to a file of the application and to nothing else', () => {
  const webapp = path.join(folder, 'webapp');
  assert.equal(fileOf(webapp, 'http://127.0.0.1/carlos/js/x.js?v=1'), path.join(webapp, 'js/x.js'));
  assert.equal(fileOf(webapp, 'http://127.0.0.1/carlos/js'), null);
  assert.equal(fileOf(webapp, 'http://127.0.0.1/carlos/%2e%2e%2fWEB-INF/web.xml'), null);
  assert.equal(fileOf(webapp, 'http://127.0.0.1/carlos/WEB-INF/web.xml'), null);
});

test('a page that is printed in another way is not the same', async () => {
  const printed = (note) => page(`<style>@media print {.note {display: none}}</style><p>Text</p>${note}`);
  const {lines, pictures} = await compare(browser, printed('<p class="note">Note</p>'), printed('<p class="note" style="display: block">Note</p>'));
  assert.match(lines[0], /^in print: \d+ points differ/);
  assert.deepEqual(pictures.map(([view]) => view), ['in print']);
});

test('a script and a style sheet that are not in the application are named', async () => {
  const files = {webapp: path.join(folder, 'webapp'), webappBefore: path.join(folder, 'webapp')};
  const linked = page('<p>Text</p><link rel="stylesheet" href="/carlos/css/gone.css?v=1"><script src="/carlos/js/x.js"></script>');
  const {lines, missing} = await compare(browser, linked, page(linked.body.replace('x.js', 'gone.js') + '<img src="/carlos/gone.png">'), files);
  assert.deepEqual(missing, ['before: no file /carlos/css/gone.css', 'after: no file /carlos/css/gone.css', 'after: no file /carlos/js/gone.js']);
  assert.ok(lines.length > 0);
});

/** Writes the answers of page tests as PageRecording.java does. */
const record = (side, name, body, {status = 200, failure = ''} = {}) => {
  fs.mkdirSync(path.join(folder, side), {recursive: true});
  fs.writeFileSync(path.join(folder, side, name + '.page'), ['GET /carlos/x', status, '', '', failure, body].join('\n'));
};

test('an answer that cannot be compared is named and never counts as the same', async (t) => {
  record('old', 'ATest.gone', OLD);
  record('new', 'ATest.new', NEW);
  for (const side of ['old', 'new']) {
    record(side, 'ATest.broken', OLD, {status: 500});
    record(side, 'ATest.failed', OLD, {failure: 'java.lang.IllegalStateException: no bean'});
    record(side, 'ATest.good', OLD);
    record(side, 'ATest.moved', '', {status: 302});
    record(side, 'ATest.values', '{"a": 1}');
    record(side, 'ATest.without', '<p>1</p><script src="/carlos/js/gone.js"></script>');
  }
  record('old', 'ATest.turned', OLD);
  record('new', 'ATest.turned', '', {status: 302});
  const said = [];
  t.mock.method(console, 'log', (line) => said.push(line));
  assert.equal(await main([path.join(folder, 'old'), path.join(folder, 'new')]), false);
  assert.deepEqual(said, [
    'NOT COMPARED ATest.broken', '    before: status 500', '    after: status 500',
    'NOT COMPARED ATest.failed', '    before: java.lang.IllegalStateException: no bean', '    after: java.lang.IllegalStateException: no bean',
    'NOT COMPARED ATest.gone', '    only before',
    'same         ATest.good',
    'NOT COMPARED ATest.new', '    only after',
    'NOT COMPARED ATest.turned', '    a page only before',
    'NOT COMPARED ATest.without', '    before: no file /carlos/js/gone.js', '    after: no file /carlos/js/gone.js',
    '1 of 7 pages look the same, 6 not compared',
    '2 answers are no pages, such as a redirect: PageComparison has compared them',
  ]);
});

test('two folders of recordings are compared by their names', async (t) => {
  record('before', 'ATest.same', OLD);
  record('after', 'ATest.same', NEW);
  record('before', 'ATest.other', OLD);
  record('after', 'ATest.other', NEW.replace('Good', 'Bad'));
  record('before', 'ATest.refused', '<p>1', {status: 403});
  record('after', 'ATest.refused', '<p>1', {status: 403});
  const said = [];
  t.mock.method(console, 'log', (line) => said.push(line));
  const isSame = await main([path.join(folder, 'before'), path.join(folder, 'after'), '--pictures', path.join(folder, 'pictures')]);
  assert.equal(isSame, false);
  assert.deepEqual(said.filter((line) => !line.startsWith(' ')),
    ['DIFFERENT    ATest.other', 'same         ATest.refused', 'same         ATest.same', '2 of 3 pages look the same, 1 different']);
  assert.equal(fs.readdirSync(path.join(folder, 'pictures')).length, 6);
  assert.equal(readRecording(path.join(folder, 'after/ATest.refused.page')).status, 403);
  await assert.rejects(main(['one']), /Usage/);
});
