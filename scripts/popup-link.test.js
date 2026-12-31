// Copyright (c) 2026 CARLOS Contributors. Clicks a link that opens a small window (open-window of js/carlosPage.js).
// SPDX-License-Identifier: GPL-3.0-or-later
const {after, before, beforeEach, test} = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');
const {launchTestChromium} = require('./lib/test-chromium');
const address = 'https://clinic.test/carlos/encounter/ViewLicense';
const link = `<a href="${address}" target="_blank" rel="noopener" data-on-click="open-window" data-window-size="400x300"><b>License</b></a>`;
let browser, page;

before(async () => { browser = await launchTestChromium(); });
after(() => browser?.close());

/** Dispatches a click on the link and gives the windows it opened and whether the browser follows the link itself. */
async function click(event = {}, {body = link, blocked = false} = {}) {
  await page.setContent(body);
  await page.addScriptTag({path: path.join(__dirname, '../src/main/webapp/js/carlosPage.js')});
  return page.evaluate(([options, isBlocked]) => {
    const opened = [];
    window.open = (url, name, features) => { opened.push({url, name, features}); return isBlocked ? null : window; };
    carlosPage.on('click', {handled: (control, seen) => seen.preventDefault()});
    let isFollowed;
    window.addEventListener('click', (seen) => { isFollowed = !seen.defaultPrevented; seen.preventDefault(); });
    document.querySelector('b').dispatchEvent(new MouseEvent('click', {bubbles: true, cancelable: true, ...options}));
    return {opened, isFollowed};
  }, [event, blocked]);
}

beforeEach(async () => {
  await page?.close();
  page = await browser.newPage();
});

test('plain click opens the popup and stops same-window navigation', async () => {
  const {opened, isFollowed} = await click();
  assert.equal(opened.length, 1);
  assert.equal(opened[0].url, address);
  assert.match(opened[0].features, /height=300,width=400/);
  assert.match(opened[0].features, /,noopener$/);
  assert.equal(opened[0].name, '_blank');
  assert.equal(isFollowed, false);
});
for (const key of ['ctrlKey', 'metaKey', 'shiftKey', 'altKey']) {
  test(`${key} click is left to native browser handling`, async () => {
    assert.deepEqual(await click({[key]: true}), {opened: [], isFollowed: true});
  });
}
test('blocked popup still stops same-window navigation', async () => {
  const {opened, isFollowed} = await click({}, {blocked: true});
  assert.equal(opened.length, 1);
  assert.equal(isFollowed, false);
});
for (const button of [1, 2]) {
  test(`button ${button} preserves native behavior`, async () => {
    assert.deepEqual(await click({button}), {opened: [], isFollowed: true});
  });
}
test('an already-handled click does not open another window', async () => {
  const {opened} = await click({}, {body: link.replace('<b>', '<b data-on-click="handled">')});
  assert.equal(opened.length, 0);
});
