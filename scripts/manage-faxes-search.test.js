/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
'use strict';
// Manage Faxes: the real page script, jQuery and patient picker in a browser, with a server that the
// test answers for. The rows and patients are FAKE.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const { launchTestChromium } = require('./lib/test-chromium');

const webapp = path.join(__dirname, '../src/main/webapp');
const read = file => fs.readFileSync(path.join(webapp, file), 'utf8');
const jsp = read('WEB-INF/jsp/admin/manageFaxes.jsp');
const patientNumber = jsp.match(/<input[^>]*id="demographic_no"[^>]*>/);
assert.ok(patientNumber, 'The patient number field is unavailable');
const PATIENTS = [{ label: 'FAKE-Alpha, Ann', value: '1' }, { label: 'FAKE-Beta, Bob', value: '2' }];
const LIBRARIES = ['library/jquery/jquery-3.7.1.min.js', 'library/jquery/jquery-ui-1.14.2.min.js',
  'library/flatpickr/flatpickr.min.js', 'js/spinner.js'];

let browser;
test.before(async () => { browser = await launchTestChromium(); });
test.after(async () => { await browser?.close(); });

/** The page with its own script; answer(form) decides what the server sends back for one fax request. */
async function openPage(t, answer) {
  const page = await browser.newPage();
  t.after(() => page.close());
  const state = { requests: [], dialogs: [] };
  page.on('dialog', dialog => {
    state.dialogs.push(dialog.message());
    return dialog.accept(dialog.type() === 'prompt' ? dialog.defaultValue() : undefined);
  });
  await page.route('**/*', route => {
    const { pathname } = new URL(route.request().url());
    if (pathname === '/js/manageFaxes.js') {
      return route.fulfill({ contentType: 'text/javascript', body: read('js/manageFaxes.js') });
    }
    if (pathname === '/demographic/SearchDemographic') return route.fulfill({ json: PATIENTS });
    if (pathname !== '/admin/ManageFaxes') return route.fulfill({ contentType: 'text/html', body: '<!DOCTYPE html>' });
    const form = Object.fromEntries(new URLSearchParams(route.request().postData()));
    state.requests.push(form);
    const reply = answer(form);
    return reply === 'unreachable' ? route.abort('connectionrefused') : route.fulfill(reply);
  });
  await page.goto('http://faxes.test/');
  await page.setContent(`<div id="oscar-spinner-screen"></div><div id="oscar-spinner"></div>
    <form id="reportForm" action="/admin/ManageFaxes"><input type="hidden" name="method" value="fetchFaxStatus">
      <input id="dateBegin" name="dateBegin"><input id="dateEnd" name="dateEnd">
      <input id="autocompletedemo">${patientNumber[0]}
      <input type="submit" id="fetch" value="Fetch"><input type="button" id="resetFaxes" value="Reset"></form>
    <div id="results"></div>`);
  for (const file of LIBRARIES) await page.addScriptTag({ path: path.join(webapp, file) });
  await page.evaluate(() => new Promise(resolve => {
    const script = document.createElement('script');
    script.src = '/js/manageFaxes.js';
    script.dataset.contextPath = '';
    for (const text of ['resendPrompt', 'resendFailed', 'completeConfirm', 'resentStatusLabel', 'resolvedStatusLabel',
      'searchFailed', 'resendUnconfirmed', 'completeUnconfirmed', 'cancelConfirm', 'cancelFailed', 'errorLabel',
      'cancelledStatusLabel']) script.dataset[text] = text;
    script.onload = () => $(resolve);
    document.head.append(script);
  }));
  /** Presses Fetch Faxes and returns the patient number the server was asked for. */
  state.search = async () => {
    const before = state.requests.length;
    await page.locator('#fetch').click();
    await page.waitForFunction(() => $.active === 0);
    assert.equal(state.requests.length, before + 1);
    return state.requests.at(-1).demographic_no;
  };
  return Object.assign(state, { page, box: page.locator('#autocompletedemo') });
}

const listed = { contentType: 'text/html', body: '<table id="content"><tbody></tbody></table>' };

async function pick(faxes, label) {
  await faxes.box.fill('');
  await faxes.box.pressSequentially('FAKE');
  await faxes.page.locator('.ui-menu-item', { hasText: label }).click();
  assert.equal(await faxes.box.inputValue(), label);
}

test('the fax search is limited to the picked patient only while the patient box still names that patient', async t => {
  const faxes = await openPage(t, () => listed);
  assert.equal(await faxes.search(), '');
  await pick(faxes, 'FAKE-Alpha, Ann');
  assert.equal(await faxes.search(), '1');

  await faxes.box.press('ControlOrMeta+A');
  await faxes.box.press('Delete');
  assert.equal(await faxes.search(), '', 'An empty patient box must list the faxes of every patient');

  await pick(faxes, 'FAKE-Alpha, Ann');
  await faxes.box.fill('FAKE-Beta');
  assert.equal(await faxes.search(), '', 'A name that was typed over the picked patient must not list that patient');

  await pick(faxes, 'FAKE-Beta, Bob');
  assert.equal(await faxes.search(), '2');
});

test('moving to another name in the open patient list does not search for the patient picked before', async t => {
  const faxes = await openPage(t, () => listed);
  await pick(faxes, 'FAKE-Alpha, Ann');
  await faxes.box.press('ArrowDown');
  await faxes.page.locator('.ui-menu-item').first().waitFor();
  await faxes.box.press('ArrowDown');
  await faxes.box.press('ArrowDown');
  assert.equal(await faxes.box.inputValue(), 'FAKE-Beta, Bob');
  assert.equal(await faxes.search(), '');
});

const row = `<table id="content"><tbody><tr><td id="status0">ERROR</td><td>
  <div data-job-id="7003" data-status="status0">
    <button class="btn btn-link" type="button" data-fax-action="view">view</button>
    <button class="btn btn-link" id="resend_7003" type="button" data-fax-action="resend" data-destination="555-555-0123">resend</button>
    <button class="btn btn-link" id="complete_7003" type="button" data-fax-action="complete">resolve</button>
  </div></td></tr></tbody></table>`;
const cancelRow = `<table id="content"><tbody><tr><td id="status0">SENT</td><td>
  <div data-job-id="7003" data-status="status0">
    <button class="btn btn-link" type="button" data-fax-action="view">view</button>
    <button class="btn btn-link" id="cancel_7003" type="button" data-fax-action="cancel">cancel</button>
  </div></td></tr></tbody></table>`;
const failures = [['refuses the request', { status: 403, body: 'Forbidden' }], ['breaks down', { status: 500, body: '' }],
  ['cannot be reached', 'unreachable']];

for (const [failure, reply] of failures) {
  test(`a fax search says that it failed when the server ${failure}`, async t => {
    let working = true;
    const faxes = await openPage(t, () => working ? { contentType: 'text/html', body: row } : reply);
    await faxes.search();
    assert.equal(await faxes.page.locator('#results tr').count(), 1);
    working = false;
    await faxes.search();
    // Rows of the search before would be read as the answer to this one.
    assert.equal(await faxes.page.locator('#results tr').count(), 0);
    assert.equal(await faxes.page.locator('#results [role=alert]').innerText(), 'searchFailed');
    working = true;
    await faxes.search();
    assert.equal(await faxes.page.locator('#results [role=alert]').count(), 0);
    assert.equal(await faxes.page.locator('#results tr').count(), 1);
  });

  for (const [action, button, method, message, prompt] of [
    ['resend', '#resend_7003', 'ResendFax', 'resendUnconfirmed', 'resendPrompt'],
    ['resolve', '#complete_7003', 'SetCompleted', 'completeUnconfirmed', 'completeConfirm'],
  ]) test(`a ${action} is reported as unconfirmed and the list is loaded again when the server ${failure}`, async t => {
    let enabledWhileReloading;
    const faxes = await openPage(t, form => form.method === method ? reply : { contentType: 'text/html', body: row });
    await faxes.search();
    await faxes.page.evaluate(() => {
      const post = $.post;
      $.post = function () {
        window.enabledWhileReloading = $('#results button:enabled').length;
        return post.apply(this, arguments);
      };
    });
    await faxes.page.locator(button).click();
    await faxes.page.waitForFunction(() => $.active === 0);
    assert.deepEqual(faxes.dialogs, [prompt, message]);
    assert.deepEqual(faxes.requests.map(form => form.method), ['fetchFaxStatus', method, 'fetchFaxStatus']);
    enabledWhileReloading = await faxes.page.evaluate(() => window.enabledWhileReloading);
    assert.equal(enabledWhileReloading, 0, 'The old buttons must stay off, because the fax may be queued already');
    assert.equal(await faxes.page.locator('#results button:enabled').count(), 3);
  });
}

test('the old buttons are gone when the list cannot be loaded again after a failed resend', async t => {
  let first = true;
  const faxes = await openPage(t, () => {
    if (!first) return 'unreachable';
    first = false;
    return { contentType: 'text/html', body: row };
  });
  await faxes.search();
  await faxes.page.locator('#resend_7003').click();
  await faxes.page.locator('#results [role=alert]').waitFor({ timeout: 5000 });
  assert.equal(await faxes.page.locator('#results button').count(), 0);
  assert.equal(faxes.requests.filter(form => form.method === 'ResendFax').length, 1);
});

test('an accepted resend and an accepted resolve change the row and load nothing again', async t => {
  for (const [button, label] of [['#resend_7003', 'resentStatusLabel'], ['#complete_7003', 'resolvedStatusLabel']]) {
    const faxes = await openPage(t, form => form.method === 'fetchFaxStatus' ? { contentType: 'text/html', body: row }
      : form.method === 'ResendFax' ? { json: { success: true } } : { status: 200, body: '' });
    await faxes.search();
    await faxes.page.locator(button).click();
    await faxes.page.waitForFunction(() => $.active === 0);
    assert.equal(await faxes.page.locator('#status0').innerText(), label);
    assert.equal(faxes.requests.length, 2);
    assert.equal(faxes.dialogs.length, 1);
  }
});

test('a refused cancel displays the server message and falls back when none is returned', async t => {
  for (const [reply, expectedAlert] of [
    [{ json: { success: false, message: 'FAKE remote provider refused cancel' } }, 'FAKE remote provider refused cancel'],
    [{ json: { success: false } }, 'cancelFailed'],
  ]) {
    const faxes = await openPage(t, form => form.method === 'CancelFax' ? reply : { contentType: 'text/html', body: cancelRow });
    await faxes.search();
    await faxes.page.locator('#cancel_7003').click();
    await faxes.page.waitForFunction(() => $.active === 0);
    assert.deepEqual(faxes.dialogs, ['cancelConfirm', expectedAlert]);
    assert.deepEqual(faxes.requests.map(form => form.method), ['fetchFaxStatus', 'CancelFax']);
    assert.equal(await faxes.page.locator('#cancel_7003').innerText(), 'errorLabel');
  }
});

test('a cancel AJAX error reports unconfirmed and reloads the fax list', async t => {
  const faxes = await openPage(t, form => form.method === 'CancelFax'
    ? { status: 500, body: '' } : { contentType: 'text/html', body: cancelRow });
  await faxes.search();
  await faxes.page.locator('#cancel_7003').click();
  await faxes.page.waitForFunction(() => $.active === 0);
  assert.deepEqual(faxes.dialogs, ['cancelConfirm', 'cancelFailed']);
  assert.deepEqual(faxes.requests.map(form => form.method), ['fetchFaxStatus', 'CancelFax', 'fetchFaxStatus']);
});
