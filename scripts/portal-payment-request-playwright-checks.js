/* SPDX-License-Identifier: GPL-2.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { launchBrowser } = require('./lib/playwright-harness');
const { runLegacyCheck } = require('./lib/legacy-check');

function staffPanel() {
  // Exercise the shipped staff controls with synthetic servlet values and an in-memory API.
  const jsp = fs.readFileSync(path.join(__dirname,
    '../src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingONPortalPaymentRequest.jsp'), 'utf8');
  const encoded = expression => `<carlos:encode value='<%= ${expression} %>' context='htmlAttribute'/>`;
  const panel = jsp.slice(jsp.indexOf('<section'))
    .replace(/data-endpoint="[^"]+"/, 'data-endpoint="/payment"')
    .replace(encoded('String.valueOf(portalPaymentPatient)'), '123')
    .replace(encoded('String.valueOf(portalPaymentBilling)'), '55')
    .replace(encoded('String.valueOf(portalPaymentMayWrite)'), 'true')
    .replace(encoded('portalPaymentDefaultDue'), '2026-12-01');
  assert.doesNotMatch(panel, /<carlos:encode|<%=/, 'Unrendered payment panel value');
  return panel.replace(/<%[^\n]*?%>/g, '');
}

async function run({ throwIfCancelled }) {
  const panel = staffPanel();
  const browser = await launchBrowser({ chromePath: process.env.CHROME_PATH });
  try {
    const page = await browser.newPage();
    const origin = 'http://127.0.0.1';
    const calls = [];
    let item;
    await page.route(origin + '/invoice', route => route.fulfill({contentType: 'text/html',
      body: '<input name="CSRF-TOKEN" value=""><script>document.addEventListener("DOMContentLoaded", () => {' +
        'window.csrfTokenReady = new Promise(resolve => setTimeout(() => {' +
        'document.querySelector("input").value = "FAKE-token"; resolve(); }, 20)); });</script>' + panel})); // nosemgrep: javascript.lang.security.audit.unknown-value-with-script-tag.unknown-value-with-script-tag -- panel is the repository's own staff JSP read from disk by staffPanel(), served only to this test's headless browser
    await page.route(origin + '/payment', async route => {
      const request = route.request();
      const fields = Object.fromEntries(new URLSearchParams(request.postData()));
      calls.push({method: request.method(), token: request.headers()['csrf-token'], fields});
      if (fields.method === 'create') {
        item = {id: 7, status: 'open', category: fields.category, amountCents: 4500, dueOn: fields.dueOn};
      } else if (fields.method === 'withdraw') {
        item.status = 'withdrawn';
      }
      await route.fulfill({json: {ok: true, created: true, requests: item ? [item] : []}});
    });
    await page.goto(origin + '/invoice');
    const send = page.getByRole('button', {name: 'Send payment request'});
    await page.waitForFunction(() => document.querySelector('[name=CSRF-TOKEN]').value !== '');
    await page.locator('[data-role=category]').selectOption('form_or_note');
    await page.locator('[data-role=dueOn]').fill('2026-12-01');
    await throwIfCancelled();
    await send.click();
    const row = page.getByRole('row').filter({hasText: 'A form or note'});
    await row.getByText('$45.00', {exact: true}).waitFor();
    await throwIfCancelled();
    await row.getByRole('button', {name: 'Withdraw'}).click();
    await row.getByText('Withdrawn', {exact: true}).waitFor();
    assert.equal(await row.getByRole('button').count(), 0);
    assert.deepEqual(calls.map(call => call.fields.method), ['list', 'create', 'list', 'withdraw', 'list']);
    for (const call of calls) {
      assert.equal(call.method, 'POST');
      assert.equal(call.token, 'FAKE-token');
      assert.equal(call.fields.demographicNo, '123');
      assert.equal(call.fields.billingNo, '55');
    }
    assert.equal(calls[3].fields.requestId, '7');
    console.log('1 staff payment request journey passed');

    // The states Michael's review found staff could not read correctly (#6430). Each page gets its own
    // in-memory API; the shipped markup and script are the ones above.
    async function panelWith(path, answer) {
      const next = await browser.newPage();
      await next.route(origin + '/' + path, route => route.fulfill({contentType: 'text/html',
        body: '<input name="CSRF-TOKEN" value="FAKE-token"><script>window.csrfTokenReady = Promise.resolve();</script>' + panel})); // nosemgrep: javascript.lang.security.audit.unknown-value-with-script-tag.unknown-value-with-script-tag -- panel is the repository's own staff JSP read from disk by staffPanel(), served only to this test's headless browser
      await next.route(origin + '/payment', async route => {
        const fields = Object.fromEntries(new URLSearchParams(route.request().postData()));
        const [status, json] = answer(fields);
        await route.fulfill({status, json});
      });
      await next.goto(origin + '/' + path);
      return next;
    }
    // 1. An invoice the patient is not the payer of: no Send control, and the reason is said.
    let screen = await panelWith('ohip', () => [200, {ok: true, eligible: false, liveForOtherPatient: 0, requests: []}]);
    await screen.getByText('This invoice is not billed to the patient', {exact: false}).waitFor();
    assert.equal(await screen.locator('[data-role=create]').isHidden(), true);
    await screen.close();
    // 1b. A paid-off invoice (the real-stack check found Send still offered): no Send control, and the
    // server's own reason is said, not the payer one.
    screen = await panelWith('paidoff', () => [200, {ok: true, eligible: false, refusal: 'nothing_owing',
      liveForOtherPatient: 0, requests: []}]);
    await screen.getByText('This invoice has nothing owing', {exact: false}).waitFor();
    assert.equal(await screen.locator('[data-role=create]').isHidden(), true);
    assert.equal(await screen.getByText('This invoice is not billed to the patient', {exact: false}).count(), 0);
    await screen.close();
    // 2. A lost acknowledgement (504 transport_failure) is "may have been sent", never "could not be sent".
    screen = await panelWith('lost', fields => fields.method === 'create'
      ? [504, {ok: false, reason: 'transport_failure', message: 'x'}]
      : [200, {ok: true, eligible: true, liveForOtherPatient: 0, requests: [
        {id: 3, status: 'pending', category: 'other', amountCents: 2000, dueOn: '2026-12-20', createdAt: '2026-12-01T10:00:00Z'}]}]);
    await screen.getByRole('button', {name: 'Send payment request'}).click();
    await screen.getByText('the request may have been sent', {exact: false}).waitFor();
    assert.equal(await screen.getByText('Do not contact the patient until you have checked', {exact: false}).count(), 1);
    assert.equal(await screen.getByText('The request could not be sent', {exact: false}).count(), 0);
    await screen.getByText('Not confirmed by the portal', {exact: true}).waitFor();
    await screen.close();
    // 2b. A portal server error (a proxy's 504 in front of the portal, which can follow its commit) reads the same.
    screen = await panelWith('proxy', fields => fields.method === 'create'
      ? [502, {ok: false, reason: 'portal_unconfirmed', message: 'x'}]
      : [200, {ok: true, eligible: true, liveForOtherPatient: 0, requests: []}]);
    await screen.getByRole('button', {name: 'Send payment request'}).click();
    await screen.getByText('the request may have been sent', {exact: false}).waitFor();
    assert.equal(await screen.getByText('The request could not be sent', {exact: false}).count(), 0);
    await screen.close();
    for (const reason of ['transport_failure', 'malformed_response', 'portal_unconfirmed']) {
      const methods = [];
      screen = await panelWith('withdraw-' + reason, fields => {
        methods.push(fields.method);
        return fields.method === 'withdraw'
          ? [504, {ok: false, reason}]
          : [200, {ok: true, requests: [{id: 10, status: 'open', category: 'other', amountCents: 2000}]}];
      });
      await screen.getByRole('button', {name: 'Withdraw'}).click();
      await screen.getByText('retry Withdraw', {exact: false}).waitFor();
      assert.doesNotMatch(await screen.locator('[data-role=status]').innerText(), /send again/i);
      assert.ok(!methods.includes('create'));
      await screen.close();
    }
    screen = await panelWith('withdrawn-replay', fields => fields.method === 'create'
      ? [200, {ok: true, created: false, request: {status: 'withdrawn'}}]
      : [200, {ok: true, requests: []}]);
    await screen.getByRole('button', {name: 'Send payment request'}).click();
    await screen.getByText('No new request was sent.', {exact: false}).waitFor();
    await screen.close();
    screen = await panelWith('withdrawal-needed', () => [200, {ok: true, eligible: false, refusal: 'settlement_unavailable',
      requests: [{id: 11, status: 'withdraw_needed', category: 'other', amountCents: 2000},
        {id: 12, status: 'withdrawn', paidAt: '2026-12-01T10:00:00Z', category: 'other', amountCents: 1000}]}]);
    await screen.getByText('The patient may still see the old amount.', {exact: false}).waitFor();
    await screen.getByText('Paid in CARLOS, withdrawn on the portal', {exact: true}).waitFor();
    assert.equal(await screen.getByRole('button', {name: 'Withdraw'}).count(), 1);
    assert.equal(await screen.locator('[data-role=create]').isHidden(), true);
    await screen.close();
    // 3. A request past its due date reads Expired, with no Withdraw.
    screen = await panelWith('expired', () => [200, {ok: true, eligible: true, liveForOtherPatient: 0, requests: [
      {id: 4, status: 'expired', category: 'other', amountCents: 2000, dueOn: '2026-11-01', createdAt: '2026-10-01T10:00:00Z'}]}]);
    await screen.getByText('Expired', {exact: false}).waitFor();
    assert.equal(await screen.getByRole('button', {name: 'Withdraw'}).count(), 0);
    await screen.close();
    // 4. A request still live for the invoice's previous patient is flagged to staff.
    screen = await panelWith('moved', () => [200, {ok: true, eligible: true, liveForOtherPatient: 1, requests: []}]);
    await screen.getByText('Withdraw needed at the portal', {exact: false}).waitFor();
    await screen.close();
    // 5. Paid here but not yet confirmed by the portal: never just "Paid", so staff know the patient may
    // still see it unpaid. Confirmed, it reads "Paid".
    screen = await panelWith('unsynced', () => [200, {ok: true, eligible: false, refusal: 'nothing_owing',
      liveForOtherPatient: 0, requests: [
        {id: 5, status: 'paid', portalSynced: false, category: 'other', amountCents: 2000, dueOn: '2026-12-20',
          createdAt: '2026-12-01T10:00:00Z'},
        {id: 6, status: 'paid', portalSynced: true, category: 'missed_appointment', amountCents: 2000,
          dueOn: '2026-12-20', createdAt: '2026-12-01T10:00:00Z'}]}]);
    await screen.getByRole('row').filter({hasText: 'Other'}).getByText('Paid, not yet on the portal', {exact: true}).waitFor();
    await screen.getByRole('row').filter({hasText: 'A missed appointment'}).getByText('Paid', {exact: true}).waitFor();
    await screen.close();
    // 6. No settlement key: no Send control, and staff are told why.
    screen = await panelWith('nokey', () => [200, {ok: true, eligible: false, refusal: 'settlement_unavailable',
      liveForOtherPatient: 0, requests: []}]);
    await screen.getByText('Payment requests are off until the portal payment settlement key is set up', {exact: false}).waitFor();
    assert.equal(await screen.locator('[data-role=create]').isHidden(), true);
    await screen.close();
    // 7. A payment changed the balance (review F2). While CARLOS replaces the request: it reads "Being
    // replaced", with no Withdraw, and Send is hidden with the reason said.
    screen = await panelWith('replacing', () => [200, {ok: true, eligible: false, refusal: 'replacement_pending',
      liveForOtherPatient: 0, requests: [
        {id: 8, status: 'replacing', category: 'other', amountCents: 10000, dueOn: '2026-12-20', createdAt: '2026-12-01T10:00:00Z'}]}]);
    await screen.getByText('Being replaced (balance changed)', {exact: true}).waitFor();
    await screen.getByText('CARLOS is replacing this invoice', {exact: false}).waitFor();
    assert.equal(await screen.locator('[data-role=create]').isHidden(), true);
    assert.equal(await screen.getByRole('button', {name: 'Withdraw'}).count(), 0);
    await screen.close();
    // 7b. Replaced: the old request reads "Replaced (balance changed)" under the new one, and only the new
    // one can be withdrawn.
    screen = await panelWith('replaced', () => [200, {ok: true, eligible: true, liveForOtherPatient: 0, requests: [
      {id: 9, status: 'open', category: 'other', amountCents: 4000, dueOn: '2026-12-20', createdAt: '2026-12-02T10:00:00Z'},
      {id: 8, status: 'replaced', category: 'other', amountCents: 10000, dueOn: '2026-12-20', createdAt: '2026-12-01T10:00:00Z'}]}]);
    const replacedRow = screen.getByRole('row').filter({hasText: '$100.00'});
    const newRow = screen.getByRole('row').filter({hasText: '$40.00'});
    await replacedRow.getByText('Replaced (balance changed)', {exact: true}).waitFor();
    await newRow.getByText('Sent to the patient', {exact: true}).waitFor();
    assert.equal(await replacedRow.getByRole('button').count(), 0);
    assert.equal(await newRow.getByRole('button', {name: 'Withdraw'}).count(), 1);
    await screen.close();
    // 7c. Withdrawn but not asked again (a new balance over the portal's maximum): staff are told to collect
    // it another way.
    screen = await panelWith('replacedonly', () => [200, {ok: true, eligible: false, refusal: 'amount_out_of_range',
      liveForOtherPatient: 0, requests: [
        {id: 8, status: 'replaced', category: 'other', amountCents: 10000, dueOn: '2026-12-20', createdAt: '2026-12-01T10:00:00Z'}]}]);
    await screen.getByText('so CARLOS withdrew the earlier request', {exact: false}).waitFor();
    await screen.getByText('collect it from the patient another way', {exact: false}).waitFor();
    assert.equal(await screen.locator('[data-role=create]').isHidden(), true);
    await screen.close();
    console.log('2 staff payment request states (not payer, paid-off invoice, lost acknowledgement, portal server error, expired, moved invoice, paid not yet on the portal, no settlement key, being replaced, replaced, withdrawn without a new request) passed');
  } finally {
    await browser.close();
  }
}
runLegacyCheck('portal-payment-request', run);
