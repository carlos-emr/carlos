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

/** Address -> what the server answers. */
const answers = new Map();
/** asked: the addresses; posted: what came with each POST. */
let browser, server, base, page, problems, asked, posted;

const html = (body, scripts = '') => `<!DOCTYPE html><html><head><script src="/carlosPage.js"></script>${scripts}</head><body>${body}</body></html>`;

before(async () => {
  browser = await launchTestChromium();
  server = http.createServer(async (request, response) => {
    asked.push(request.url);
    let sent = '';
    for await (const piece of request) sent += piece;
    if (request.method === 'POST') {
      posted.push({address: request.url, token: request.headers['csrf-token'], by: request.headers['x-requested-with'],
        type: request.headers['content-type'].split(';')[0], body: sent});
    }
    const answer = answers.get(request.url);
    const {status = 200, body, wait, location} = typeof answer === 'string' ? {body: answer} : answer ?? {status: 404, body: ''};
    if (wait) await wait;
    if (status === 0) return void request.socket.destroy();
    response.writeHead(location ? 302 : status, {
      'Content-Type': request.url.endsWith('.js') ? 'text/javascript' : 'text/html; charset=utf-8',
      'Content-Security-Policy': POLICY,
      ...(location && {Location: location}),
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
  [asked, posted, problems] = [[], [], []];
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

test('a dialog that closes and a pointer that enters are heard', async () => {
  await open(`<dialog id="d" data-on-close="closed" data-on-cancel="cancelled"><button id="x">x</button></dialog>
      <div data-on-pointerenter="outer"><p id="p" data-on-pointerenter="enter" data-on-pointerleave="leave">p</p></div><p id="q">q</p>
      <div id="o" popover data-on-beforetoggle="toggling">o</div>`,
    `const note = (name) => () => seen.push(name);
     carlosPage.on('close', {closed: note('close')});
     carlosPage.on('cancel', {cancelled: note('cancel')});
     carlosPage.on('beforetoggle', {toggling: note('beforetoggle')});
     carlosPage.on('pointerenter', {enter: note('enter'), outer: note('outer')});
     carlosPage.on('pointerleave', {leave: note('leave')});`);
  await page.evaluate(() => { document.getElementById('o').showPopover(); document.getElementById('o').hidePopover(); });
  await page.hover('#p');
  await page.hover('#q');
  await page.evaluate(() => document.getElementById('d').showModal());
  await page.click('#x');
  await page.keyboard.press('Escape');
  await page.waitForFunction(() => window.seen.includes('close'));
  assert.deepEqual(await seen(), ['beforetoggle', 'beforetoggle', 'outer', 'enter', 'leave', 'cancel', 'close']);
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

test('each name that no script has is reported, before somebody needs it', async () => {
  answers.set('/part', '<p data-start="lab.lost"><select data-on-change="lab.lost"></select></p>');
  await open(`<form data-on-submit="lab.chekc"><button id="b" data-on-click="nobody">x</button></form>
      <p data-start="lab.lsit"></p><p data-start="known"></p><b data-on-click="late" data-start="late"></b><div id="here"></div>`,
    `carlosPage.start('known', () => {});
     document.addEventListener('DOMContentLoaded', () => { carlosPage.on('click', {late: () => {}}); carlosPage.start('late', () => {}); });`);
  // The report waits for what the other scripts do when the page has been read. A later timer runs after it.
  await page.evaluate(() => new Promise((done) => { setTimeout(done, 0); }));
  assert.deepEqual(problems, ['No script has the action lab.chekc for submit', 'No script has the action nobody for click', 'No script has the start lab.lsit']);
  await page.evaluate(() => carlosPage.load(document.getElementById('here'), '/part'));
  assert.deepEqual(problems.slice(3), ['No script has the start lab.lost', 'No script has the action lab.lost for change']);
});

test('an element that comes later is reported when somebody uses it', async () => {
  await open('<div id="here"></div>');
  await page.evaluate(() => { document.getElementById('here').innerHTML = '<button id="b" data-on-click="nobody">x</button>'; });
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

test('each part starts once with its settings', async () => {
  await open(`<ul data-start="list" data-settings='{"size":2}'></ul><ul data-start="list" data-settings='{"size":3}'></ul>`,
    `carlosPage.start('list', (list) => seen.push(JSON.parse(list.dataset.settings).size));
     document.addEventListener('DOMContentLoaded', () => carlosPage.begin(document));`);
  assert.deepEqual(await seen(), [2, 3]);
});

test('a part starts when all script files have run, not in the middle of its own', async () => {
  answers.set('/second.js', "seen.push('second file');");
  answers.set('/page.js', `'use strict'; window.seen = [];
    carlosPage.start('list', () => seen.push(text));
    const text = 'started';`);
  answers.set('/page', html('<p data-start="list"></p>', '<script defer src="/page.js"></script><script defer src="/second.js"></script>'));
  await page.goto(base + '/page');
  assert.deepEqual(await seen(), ['second file', 'started']);
  assert.deepEqual(problems, []);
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

test('a load that fails after a later one is shown says nothing', async () => {
  let release;
  answers.set('/slow', {status: 500, body: 'slow', wait: new Promise((resolve) => { release = resolve; })});
  answers.set('/slow-part', {body: '<script src="/gone.js"></script>'});
  answers.set('/gone.js', {status: 404, body: '', wait: new Promise((resolve) => { release = ((before) => () => { before(); resolve(); })(release); })});
  answers.set('/fast', 'fast');
  await open('<div id="here"></div>', `window.three = () => { const here = document.getElementById('here');
    window.older = Promise.all([carlosPage.load(here, '/slow'), carlosPage.load(here, '/slow-part')]); return carlosPage.load(here, '/fast'); };`);
  await page.evaluate(() => three());
  release();
  assert.equal(await page.evaluate(() => older.then(() => 'quiet', (error) => error.message)), 'quiet');
  assert.equal(await page.textContent('#here'), 'fast');
});

test('a refused load changes nothing and tells its status', async () => {
  answers.set('/refused', {status: 403, body: 'no'});
  await open('<div id="here">before</div>');
  assert.equal(await page.evaluate(() => carlosPage.load(document.getElementById('here'), '/refused').catch((error) => error.status)), 403);
  assert.equal(await page.textContent('#here'), 'before');
});

/** A page that sends data. Its token comes from the page if it has one, otherwise from the address of CSRFGuard. */
async function openSender(body = '<input type="hidden" name="CSRF-TOKEN" value="T-1">') {
  answers.set('/share/javascript/carlosCsrfForm.js', webapp('share/javascript/carlosCsrfForm.js'));
  answers.set('/page', html(body, '<script defer src="/share/javascript/carlosCsrfForm.js"></script>'));
  await page.goto(base + '/page');
}
const failure = (address) => page.evaluate((to) => carlosPage.send(to).then(() => 'sent', (error) => error.status ?? error.message), address);

test('data goes to the server with the token and in the form that a form has', async () => {
  answers.set('/lab/Sign', '{"signed": 1}');
  await openSender();
  const answer = await page.evaluate(async () => (await carlosPage.send('/lab/Sign', {review: 17, text: 'a & b', kinds: ['x', 'y'], none: null, no: undefined})).json());
  assert.deepEqual(answer, {signed: 1});
  assert.deepEqual(posted, [{address: '/lab/Sign', token: 'T-1', by: 'XMLHttpRequest', type: 'application/x-www-form-urlencoded',
    body: 'review=17&text=a+%26+b&kinds=x&kinds=y&none=&no='}]);
});

test('a form, a form with a file, pairs of values and JSON can be sent as well', async () => {
  answers.set('/save', 'saved');
  answers.set('/csrfguard', 'var masterTokenValue = "T-2";');
  await openSender('<form id="f"><input name="a" value="1"><input name="a" value="2"></form>');
  await page.evaluate(async () => {
    const form = () => new FormData(document.getElementById('f'));
    await carlosPage.send('/save', form());
    const withFile = form();
    withFile.append('file', new File(['FAKE'], 'fake.txt'));
    await carlosPage.send('/save', withFile);
    await carlosPage.send('/save', [['b', 1], ['b', 2]]);
    await carlosPage.send('/save', new Blob([JSON.stringify({c: 3})], {type: 'application/json'}));
    await carlosPage.send('/save');
  });
  assert.deepEqual(posted.map((one) => one.token), ['T-2', 'T-2', 'T-2', 'T-2', 'T-2']);
  assert.deepEqual(posted.map((one) => one.type.replace('application/', '')), ['x-www-form-urlencoded', 'multipart/form-data', 'x-www-form-urlencoded', 'json', 'x-www-form-urlencoded']);
  assert.deepEqual([0, 2, 3, 4].map((one) => posted[one].body), ['a=1&a=2', 'b=1&b=2', '{"c":3}', '']);
  assert.match(posted[1].body, /filename="fake\.txt"[^]*FAKE/);
});

test('data that a script reads come the same way', async () => {
  answers.set('/lab/ReviewsData?days=30', '[{"id": 17}]');
  answers.set('/lab/Refused', {status: 403, body: 'no'});
  answers.set('/lab/Ended', {location: '/logoutPage'});
  answers.set('/logoutPage', 'signed out');
  await open('');
  const read = (address) => page.evaluate((from) => carlosPage.get(from).then((answer) => answer.json(), (error) => error.status), address);
  assert.deepEqual([await read('/lab/ReviewsData?days=30'), await read('/lab/Refused'), await read('/lab/Ended')], [[{id: 17}], 403, 401]);
  assert.deepEqual(posted, []);
});

test('data arrive also when the page is closed at once', async () => {
  answers.set('/other', 'other');
  answers.set('/lock/Release', '');
  await openSender();
  await page.evaluate(() => { window.addEventListener('pagehide', () => { carlosPage.send('/lock/Release', {note: 5}, {keepalive: true}); }); });
  await page.goto(base + '/other');
  for (let tries = 0; posted.length === 0 && tries < 50; tries++) await page.waitForTimeout(100);
  assert.deepEqual(posted.map(({address, token, body}) => [address, token, body]), [['/lock/Release', 'T-1', 'note=5']]);
});

test('a refused or lost request is an error, never a silent nothing', async () => {
  answers.set('/refused', {status: 403, body: 'no'});
  answers.set('/lost', {status: 0});
  await openSender();
  assert.equal(await failure('/refused'), 403);
  assert.equal(await failure('/lost'), 'Failed to fetch');
});

test('without a token nothing is sent', async () => {
  await openSender('');
  assert.match(await failure('/save'), /CSRFGuard request failed with status 404/);
  assert.deepEqual(posted, []);
});

test('the page has to link the file that knows the token', async () => {
  await open('');
  assert.equal(await failure('/save'), 'A page that sends data links /share/javascript/carlosCsrfForm.js');
});

test('the way to the page for signing in means that the session has ended', async () => {
  for (const [from, to] of [['/a', '/logoutPage'], ['/b', '/carlos/index'], ['/c', '/carlos/login?x=1'], ['/d', '/carlos/administration/index'], ['/e', '/lab/Saved']]) {
    answers.set(from, {location: to});
    answers.set(to, 'some page');
  }
  await openSender('<div id="here">before</div><input type="hidden" name="CSRF-TOKEN" value="T-1">');
  const load = (address) => page.evaluate((from) => carlosPage.load(document.getElementById('here'), from).then(() => 'loaded', (error) => error.status), address);
  assert.deepEqual([await failure('/a'), await failure('/b'), await failure('/c'), await failure('/d'), await failure('/e')], [401, 401, 401, 'sent', 'sent']);
  assert.deepEqual([await load('/a'), await load('/b'), await load('/c')], [401, 401, 401]);
  assert.equal(await page.textContent('#here'), 'before');
  assert.equal(await load('/e'), 'loaded');
});

test('the example in the standard does what the user expects', async () => {
  const standard = fs.readFileSync(path.join(__dirname, '../docs/architecture/pages.md'), 'utf8');
  const script = standard.split('\n## Example\n')[1].split('```js\n')[1].split('```')[0];
  answers.set('/reviews.js', script);
  answers.set('/carlosCsrfForm.js', webapp('share/javascript/carlosCsrfForm.js'));
  const settings = JSON.stringify({signAddress: '/lab/ReviewSign', signed: 'Signed', notSigned: 'Not signed', signedOut: 'Sign in again'});
  answers.set('/reviews', html(`<div data-start="lab.reviews" data-settings='${settings}'><output id="message"></output>
      <button id="a" data-on-click="lab.sign" data-review="17">Sign</button><button id="b" data-on-click="lab.sign" data-review="18">Sign</button></div>
      <input id="note"><input type="hidden" name="CSRF-TOKEN" value="T-1">`, '<script defer src="/carlosCsrfForm.js"></script><script defer src="/reviews.js"></script>'));
  await page.goto(base + '/reviews');
  const message = () => page.textContent('#message');
  const press = async (id) => {
    const answered = page.waitForResponse((response) => response.request().method() === 'POST');
    await page.focus('#' + id);
    await page.keyboard.press('Enter');
    await answered;
  };

  answers.set('/lab/ReviewSign', {status: 500, body: ''});
  await press('a');
  await page.waitForFunction(() => document.getElementById('message').textContent);
  assert.equal(await message(), 'Not signed');
  answers.set('/lab/ReviewSign', {location: '/logoutPage'});
  answers.set('/logoutPage', '');
  await press('a');
  await page.waitForFunction(() => document.getElementById('message').textContent === 'Sign in again');

  let go;
  answers.set('/lab/ReviewSign', '');
  await press('a');
  await page.waitForSelector('#a', {state: 'detached'});
  assert.deepEqual([await message(), await page.evaluate(() => document.activeElement.textContent)], ['', 'Signed']);
  answers.set('/lab/ReviewSign', {body: '', wait: new Promise((resolve) => { go = resolve; })});
  await page.click('#b');
  await page.focus('#note');
  go();
  await page.waitForSelector('#b', {state: 'detached'});
  assert.equal(await page.evaluate(() => document.activeElement.id), 'note');
  assert.deepEqual(posted.map(({token, body}) => [token, body]), [...Array(3).fill(['T-1', 'review=17']), ['T-1', 'review=18']]);
});

test('HTML that people have written loses what a page would obey', async () => {
  answers.set('/purify.js', webapp('library/dompurify/purify.min.js'));
  answers.set('/page', html('<div id="here"></div>', '<script defer src="/purify.js"></script>'));
  await page.goto(base + '/page');
  const clean = (written, kept) => page.evaluate(([one, two]) => carlosPage.clean(one, two), [written, kept]);
  const written = `<p id="p" class="c" title="t" data-on-click="lab.delete" data-start="focus" data-address="/other" data-node="7" onclick="f()">text
    <b style="color: red">bold</b><a href="javascript:f()">a</a><a href="/x">x</a></p><script>f()</script>`;
  assert.equal(await clean(written), `<p id="p" class="c" title="t">text
    <b style="color: red">bold</b><a>a</a><a href="/x">x</a></p>`);
  assert.match(await clean(written, ['data-node']), /^<p id="p" class="c" title="t" data-node="7">text/);
  const controls = `<form action="/delete" method="post"><label for="delete">text</label><button name="delete" value="7">more</button>
    <input type="hidden" name="messageNo" value="8"><select name="s"><option>one</option></select><textarea name="t">two</textarea></form><style>p { display: none }</style>`;
  assert.equal((await clean('<p>first</p>' + controls)).replace(/\s+/g, ' '), '<p>first</p>textmore <option>one</option>two');
  assert.match(await clean(controls, ['button']), /^text<button name="delete" value="7">more<\/button>/);
});

test('the editor of messages works with clean HTML', async () => {
  answers.set('/purify.js', webapp('library/dompurify/purify.min.js'));
  answers.set('/editor.js', webapp('library/toastui/toastui-editor-all.min.js'));
  answers.set('/page', html('<div id="here"></div>', '<script defer src="/purify.js"></script><script defer src="/editor.js"></script>'));
  await page.goto(base + '/page');
  const shown = (sanitizer) => page.evaluate(async (name) => {
    const text = '# One\n\ntext\n\n* [x] done\n* [ ] open\n\n| a | b |\n| - | - |\n| c | d |\n\n```js\ncode\n```\n\n<b data-on-click="lab.delete">b</b>';
    const contents = (element) => element.querySelector('.toastui-editor-contents').innerHTML.replace(/data-nodeid="\d+"/g, 'data-nodeid');
    const make = (options) => {
      const element = document.createElement('div');
      document.body.append(element);
      const editor = toastui.Editor.factory({el: element, usageStatistics: false, ...options,
        customHTMLSanitizer: name === 'clean' ? (html) => carlosPage.clean(html) : (html) => DOMPurify.sanitize(html)});
      return {element, editor};
    };
    const read = make({viewer: true, initialValue: text});
    const written = make({initialEditType: 'wysiwyg'});
    written.editor.setHTML('<p>text <strong>bold</strong></p><ul><li>one</li></ul><table><thead><tr><th>a</th></tr></thead><tbody><tr><td>c</td></tr></tbody></table>');
    const marked = make({initialEditType: 'markdown', previewStyle: 'vertical'});
    marked.editor.setMarkdown(text);
    // A change of one line replaces only that part of the preview, which the editor finds by an attribute.
    marked.editor.setSelection([3, 1], [3, 5]);
    marked.editor.replaceSelection('other');
    await new Promise((done) => { setTimeout(done, 300); });
    return {read: contents(read.element), written: written.editor.getHTML(), marked: contents(marked.element.querySelector('.toastui-editor-md-preview'))};
  }, sanitizer);
  const before = await shown('as before');
  assert.match(before.read, /<h1[^>]*>One<\/h1>[^]*<p[^>]*>text<\/p>[^]*<td[^>]*>c<\/td>/);
  assert.match(before.written, /<strong>bold<\/strong>[^]*<th>/);
  assert.match(before.marked, /<p data-nodeid[^>]*>other<\/p>/);
  const without = (text) => text.replace(' data-on-click="lab.delete"', '');
  assert.deepEqual(await shown('clean'), {read: without(before.read), written: before.written, marked: without(before.marked)});
});

test('a window opened by a link tells the page behind it and closes', async () => {
  answers.set('/child', html('<button id="done" data-on-click="child.done">x</button>', '<script defer src="/child.js"></script>'));
  answers.set('/child.js', `carlosPage.on('click', {'child.done': () => {
    carlosPage.tell('carlos:note-signed', {note: 17, tags: ['a']}); window.close(); }});`);
  await open('<a id="open" href="/child" data-on-click="open-window" data-window="notes" data-window-size="500x400">x</a>',
    `window.addEventListener('carlos:note-signed', (event) => seen.push(event.detail));`);
  const [child] = await Promise.all([page.waitForEvent('popup'), page.click('#open')]);
  await child.waitForLoadState();
  assert.equal(await child.evaluate(() => window.name), 'notes');
  await Promise.all([child.waitForEvent('close'), child.click('#done')]);
  assert.deepEqual(await seen(), [{note: 17, tags: ['a']}]);
  assert.equal(page.url(), base + '/page');
});

test('a page in a frame tells the page around it', async () => {
  answers.set('/inside', html('<button id="done" data-on-click="inside.done">x</button>', '<script defer src="/inside.js"></script>'));
  answers.set('/inside.js', "carlosPage.on('click', {'inside.done': () => carlosPage.tell('carlos:saved', {id: 3})});");
  await open('<iframe src="/inside"></iframe>', "window.addEventListener('carlos:saved', (event) => seen.push(event.detail));");
  await page.frameLocator('iframe').locator('#done').click();
  assert.deepEqual(await seen(), [{id: 3}]);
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

test('the first field of a page gets the focus, and its text is selected only if the page says so', async () => {
  await open('<input id="other"><input id="field" value="FAKE" data-start="focus">');
  assert.equal(await page.evaluate(() => document.activeElement.id), 'field');
  await page.keyboard.type('x');
  assert.match(await page.inputValue('#field'), /^(xFAKE|FAKEx)$/);
  await open('<input id="other"><input id="field" value="FAKE" data-start="focus-and-select">');
  await page.keyboard.type('x');
  assert.equal(await page.inputValue('#field'), 'x');
});

test('a table is sorted and searched with the options and texts from its attributes', async () => {
  const library = 'library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js';
  answers.set('/jquery.js', webapp('library/jquery/jquery-3.7.1.min.js'));
  answers.set('/tables.js', webapp(library));
  answers.set('/dataTable.js', webapp('js/dataTable.js'));
  answers.set('/fr.json', '{"zeroRecords": "Aucune ligne"}');
  answers.set('/page', html(`<table id="t" data-start="data-table" data-page-length="25" data-order='[[1, "desc"]]' data-language='{"url": "/fr.json"}'>
    <thead><tr><th>Name</th><th>Number</th></tr></thead>
    <tbody><tr><td>b</td><td>1</td></tr><tr><td>a</td><td>3</td></tr><tr><td>c</td><td>2</td></tr></tbody></table>`,
    ['jquery', 'tables', 'dataTable'].map((name) => `<script defer src="/${name}.js"></script>`).join('')));
  await page.goto(base + '/page');
  await page.waitForSelector('#t_filter input');
  assert.deepEqual(await page.locator('#t tbody td:first-child').allTextContents(), ['a', 'c', 'b']);
  assert.equal(await page.inputValue('#t_length select'), '25');
  await page.fill('#t_filter input', 'nobody');
  assert.equal(await page.textContent('#t tbody'), 'Aucune ligne');
  assert.deepEqual(problems, []);
});

test('confirm-click asks before continuing and stops only when cancelled', async () => {
  await open(`<button id="ask" type="button" data-on-click="confirm-click" data-confirm="FAKE confirm?">Go</button>
    <button id="plain" type="button" data-on-click="confirm-click">Plain</button>`,
    `window.asked = [];
     window.answer = true;
     window.confirm = (msg) => { asked.push(msg); return window.answer; };
     window.events = [];
     document.addEventListener('click', (e) => {
       if (e.target.tagName === 'BUTTON') events.push([e.target.id, e.defaultPrevented]);
     });`);
  await page.click('#ask');
  await page.evaluate(() => { window.answer = false; });
  await page.click('#ask');
  await page.click('#plain');
  assert.deepEqual(await page.evaluate(() => window.asked), ['FAKE confirm?', 'FAKE confirm?']);
  assert.deepEqual(await page.evaluate(() => window.events), [['ask', false], ['ask', true], ['plain', false]]);
  assert.deepEqual(problems, []);
});

test('confirm-submit stops submission when cancelled and submits when accepted or unconfigured', async () => {
  answers.set('/submitted?', html('<p id="done">ok</p>'));
  await open(`<form id="f1" action="/submitted" method="get" data-on-submit="confirm-submit" data-confirm="FAKE save?"><button id="s1" type="submit">Save</button></form>
    <form id="f2" action="/submitted" method="get" data-on-submit="confirm-submit"><button id="s2" type="submit">Plain</button></form>`,
    `window.asked = []; window.answer = false; window.confirm = (msg) => { asked.push(msg); return window.answer; };`);
  await page.click('#s1');
  assert.equal(page.url(), base + '/page');
  assert.deepEqual(await page.evaluate(() => window.asked), ['FAKE save?']);
  await page.evaluate(() => { window.answer = true; });
  await Promise.all([page.waitForURL(base + '/submitted*'), page.click('#s1')]);
  assert.equal(await page.textContent('#done'), 'ok');

  await open(`<form id="f2" action="/submitted" method="get" data-on-submit="confirm-submit"><button id="s2" type="submit">Plain</button></form>`,
    `window.asked = []; window.confirm = (msg) => { asked.push(msg); return false; };`);
  await Promise.all([page.waitForURL(base + '/submitted*'), page.click('#s2')]);
  assert.equal(await page.textContent('#done'), 'ok');
  assert.deepEqual(problems, []);
});

test('navigate follows same-origin data-href and data-url and prefers data-href', async () => {
  answers.set('/dest-a', html('<p id="here">A</p>'));
  answers.set('/dest-b', html('<p id="here">B</p>'));
  await open('<button id="go" type="button" data-on-click="navigate" data-href="/dest-a" data-url="/dest-b">Go</button>');
  await Promise.all([page.waitForURL(base + '/dest-a'), page.click('#go')]);
  assert.equal(await page.textContent('#here'), 'A');

  await open('<button id="go" type="button" data-on-click="navigate" data-url="/dest-b">Go</button>');
  await Promise.all([page.waitForURL(base + '/dest-b'), page.click('#go')]);
  assert.equal(await page.textContent('#here'), 'B');
  assert.deepEqual(problems, []);
});

test('navigate rejects javascript, data, protocol-relative, cross-origin, malformed, and empty targets', async () => {
  const badTargets = [
    ['js', 'javascript:window.bad=1'],
    ['data', 'data:text/html,<script>window.bad=1</script>'],
    ['proto-rel', '//evil.example/x'],
    ['same-origin-proto-rel', '//' + new URL(base).host + '/dest-a'],
    ['cross-origin', 'https://evil.example/x'],
    ['malformed', 'http://[::1'],
    ['whitespace', '   '],
    ['empty', ''],
  ];
  const buttons = badTargets.map(([id, target]) =>
    `<button id="${id}" type="button" data-on-click="navigate" data-href="${target.replaceAll('"', '&quot;')}">${id}</button>`).join('');
  await open(buttons);
  for (const [id] of badTargets) {
    await page.click('#' + id);
    assert.equal(page.url(), base + '/page', id);
  }
  assert.equal(await page.evaluate(() => Boolean(window.bad)), false);
  assert.deepEqual(problems, []);
});

test('submit-form submits enclosing form on change and honors data-require-value', async () => {
  answers.set('/submitted?req=v1', html('<p id="done">submitted</p>'));
  answers.set('/submitted?any=', html('<p id="done">submitted</p>'));
  await open(`<form action="/submitted" method="get">
      <select id="req" name="req" data-on-change="submit-form" data-require-value="true">
        <option value="v1">One</option>
        <option value="">Empty</option>
      </select>
    </form>
    <select id="orphan" data-on-change="submit-form"><option value="a">A</option><option value="b">B</option></select>`);
  await page.selectOption('#orphan', 'b');
  await page.selectOption('#req', '');
  assert.equal(page.url(), base + '/page');
  await Promise.all([page.waitForURL(base + '/submitted?req=v1'), page.selectOption('#req', 'v1')]);
  assert.equal(await page.textContent('#done'), 'submitted');

  await open(`<form action="/submitted" method="get">
      <select id="any" name="any" data-on-change="submit-form">
        <option value="v1">One</option>
        <option value="">Empty</option>
      </select>
    </form>`);
  await Promise.all([page.waitForURL(base + '/submitted?any='), page.selectOption('#any', '')]);
  assert.equal(await page.textContent('#done'), 'submitted');
  assert.deepEqual(problems, []);
});

test('close-and-refresh calls opener.refresh by default, handles missing refresh, reloads on request, and ignores cross-origin opener', async () => {
  answers.set('/child-refresh', html('<button id="done" type="button" data-on-click="close-and-refresh">Done</button>'));
  answers.set('/child-reload', html('<button id="done" type="button" data-on-click="close-and-refresh" data-opener-action="reload">Done</button>'));

  await open('<a id="open" href="/child-refresh" data-on-click="open-window">Open</a>',
    `window.refresh = () => seen.push('refreshed');`);
  let [child] = await Promise.all([page.waitForEvent('popup'), page.click('#open')]);
  await child.waitForLoadState();
  await Promise.all([child.waitForEvent('close'), child.click('#done')]);
  assert.deepEqual(await seen(), ['refreshed']);

  await open('<a id="open" href="/child-refresh" data-on-click="open-window">Open</a>');
  [child] = await Promise.all([page.waitForEvent('popup'), page.click('#open')]);
  await child.waitForLoadState();
  await Promise.all([child.waitForEvent('close'), child.click('#done')]);
  assert.deepEqual(problems, []);

  await open('<a id="open" href="/child-reload" data-on-click="open-window">Open</a>');
  await page.evaluate(() => { window.__reloadSentinel = true; });
  const beforeReload = asked.filter((url) => url === '/page').length;
  [child] = await Promise.all([page.waitForEvent('popup'), page.click('#open')]);
  await child.waitForLoadState();
  await Promise.all([child.waitForEvent('close'), child.click('#done')]);
  await page.waitForFunction(() => window.__reloadSentinel === undefined);
  await page.waitForLoadState('load');
  assert.ok(asked.filter((url) => url === '/page').length >= beforeReload + 1);

  await open('<a id="open" href="/child-reload" data-on-click="open-window">Open</a>');
  [child] = await Promise.all([page.waitForEvent('popup'), page.click('#open')]);
  await child.waitForLoadState();
  await page.goto(base.replace('127.0.0.1', 'localhost') + '/page');
  await Promise.all([child.waitForEvent('close'), child.click('#done')]);
  assert.deepEqual(problems, []);
});

test('auto-close-and-refresh refreshes or reloads opener and closes automatically', async () => {
  answers.set('/auto-refresh', html('<div data-start="auto-close-and-refresh"></div>'));
  answers.set('/auto-reload', html('<div data-start="auto-close-and-refresh" data-opener-action="reload"></div>'));

  await open('<a id="open" href="/auto-refresh" data-on-click="open-window">Open</a>',
    `window.refresh = () => seen.push('auto-refreshed');`);
  let [child] = await Promise.all([page.waitForEvent('popup'), page.click('#open')]);
  if (!child.isClosed()) await child.waitForEvent('close');
  assert.deepEqual(await seen(), ['auto-refreshed']);

  await open('<a id="open" href="/auto-reload" data-on-click="open-window">Open</a>');
  await page.evaluate(() => { window.__reloadSentinel = true; });
  const beforeReload = asked.filter((url) => url === '/page').length;
  [child] = await Promise.all([page.waitForEvent('popup'), page.click('#open')]);
  if (!child.isClosed()) await child.waitForEvent('close');
  await page.waitForFunction(() => window.__reloadSentinel === undefined);
  await page.waitForLoadState('load');
  assert.ok(asked.filter((url) => url === '/page').length >= beforeReload + 1);

  answers.set('/auto-cross', html('<div data-start="auto-close-and-refresh"></div>'));
  await page.goto(base.replace('127.0.0.1', 'localhost') + '/page');
  await open('<a id="open" href="/auto-cross" data-on-click="open-window">Open</a>');
  [child] = await Promise.all([page.waitForEvent('popup'), page.click('#open')]);
  if (!child.isClosed()) await child.waitForEvent('close');
  assert.deepEqual(problems, []);
});

test('auto-close closes immediately, delays for valid data-delay-ms, and falls back for invalid delay', async () => {
  answers.set('/close-now', html('<div data-start="auto-close"></div>'));
  answers.set('/close-delay', html('<div data-start="auto-close" data-delay-ms="150"></div>'));
  answers.set('/close-neg', html('<div data-start="auto-close" data-delay-ms="-5"></div>'));
  answers.set('/close-abc', html('<div data-start="auto-close" data-delay-ms="abc"></div>'));
  await open(`<a id="now" href="/close-now" data-on-click="open-window">now</a>
    <a id="delay" href="/close-delay" data-on-click="open-window">delay</a>
    <a id="neg" href="/close-neg" data-on-click="open-window">neg</a>
    <a id="abc" href="/close-abc" data-on-click="open-window">abc</a>`);

  for (const id of ['now', 'neg', 'abc']) {
    const [child] = await Promise.all([page.waitForEvent('popup'), page.click('#' + id)]);
    if (!child.isClosed()) await child.waitForEvent('close');
  }
  const startedAt = Date.now();
  const [delayed] = await Promise.all([page.waitForEvent('popup'), page.click('#delay')]);
  if (!delayed.isClosed()) await delayed.waitForEvent('close');
  assert.ok(Date.now() - startedAt >= 120, 'expected delayed close to wait at least ~150ms');
  assert.deepEqual(problems, []);
});

test('auto-print, auto-back, and window-focus run on startup', async () => {
  answers.set('/print-spy.js', `'use strict'; window.prints = 0; window.focuses = 0;
    window.print = () => { window.prints += 1; };
    window.focus = () => { window.focuses += 1; };`);
  answers.set('/print', `<!DOCTYPE html><html><head><script src="/print-spy.js"></script><script src="/carlosPage.js"></script></head>
    <body data-start="auto-print"><div data-start="window-focus"></div></body></html>`);
  await page.goto(base + '/print');
  assert.deepEqual(await page.evaluate(() => [window.prints, window.focuses]), [1, 1]);

  answers.set('/first', html('<a id="next" href="/second">Next</a>'));
  answers.set('/second', html('<div data-start="auto-back"></div>'));
  await page.goto(base + '/first');
  await page.click('#next');
  await page.waitForURL(base + '/first');
  assert.deepEqual(problems, []);
});

test('dataTable.js honors data-language-url alongside native attributes and guards missing jQuery', async () => {
  const library = 'library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js';
  answers.set('/jquery.js', webapp('library/jquery/jquery-3.7.1.min.js'));
  answers.set('/tables.js', webapp(library));
  answers.set('/dataTable.js', webapp('js/dataTable.js'));
  answers.set('/fr.json', '{"zeroRecords": "Aucune ligne"}');
  answers.set('/page', html(`<table id="t" data-start="data-table" data-searching="false" data-length-menu='[[10,25,-1],[10,25,"All"]]' data-language-url="/fr.json">
    <thead><tr><th>Name</th></tr></thead><tbody></tbody></table>`,
    ['jquery', 'tables', 'dataTable'].map((name) => `<script defer src="/${name}.js"></script>`).join('')));
  await page.goto(base + '/page');
  await page.waitForSelector('#t_length select');
  assert.equal(await page.locator('#t_filter').count(), 0);
  assert.equal(await page.locator('#t_length option').last().textContent(), 'All');
  assert.equal(await page.textContent('#t tbody'), 'Aucune ligne');

  answers.set('/no-jq', html('<table data-start="data-table"><thead><tr><th>A</th></tr></thead><tbody></tbody></table>',
    '<script defer src="/dataTable.js"></script>'));
  await page.goto(base + '/no-jq');
  answers.set('/no-dt', html('<table data-start="data-table"><thead><tr><th>A</th></tr></thead><tbody></tbody></table>',
    '<script defer src="/jquery.js"></script><script defer src="/dataTable.js"></script>'));
  await page.goto(base + '/no-dt');
  assert.deepEqual(problems, []);
});

test('datePicker.js initializes flatpickr with defaults, custom options, and missing-library guard', async () => {
  answers.set('/flatpickr.js', webapp('library/flatpickr/flatpickr.min.js'));
  answers.set('/datePicker.js', webapp('js/datePicker.js'));
  answers.set('/page', html(`<input id="d1" type="text" data-start="date-picker">
    <input id="d2" type="text" data-start="date-picker" data-date-format="Y/m/d" data-allow-input="false">`,
    '<script defer src="/flatpickr.js"></script><script defer src="/datePicker.js"></script>'));
  await page.goto(base + '/page');
  const config = await page.evaluate(() => {
    const first = document.getElementById('d1')._flatpickr;
    const second = document.getElementById('d2')._flatpickr;
    return [
      [Boolean(first), first.config.dateFormat, first.config.allowInput],
      [Boolean(second), second.config.dateFormat, second.config.allowInput],
    ];
  });
  assert.deepEqual(config, [[true, 'Y-m-d', true], [true, 'Y/m/d', false]]);

  answers.set('/no-fp', html('<input id="d1" type="text" data-start="date-picker">',
    '<script defer src="/datePicker.js"></script>'));
  await page.goto(base + '/no-fp');
  assert.deepEqual(problems, []);
});

